package com.crowleysimon.contacts.ui.screens.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.contacts.R
import com.crowleysimon.contacts.data.ContactSummary
import com.crowleysimon.contacts.ui.ContactIntents
import com.crowleysimon.contacts.ui.ContactsViewModel
import com.crowleysimon.contacts.ui.components.ContactRow
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.contacts.ui.components.literalDigitChar
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.isInitialPress

data class SearchCallbacks(
    val onQueryChange: (String) -> Unit,
    val onOpen: (Long) -> Unit,
    val onActions: (Long) -> Unit,
    val onClose: () -> Unit,
    val onAppend: (String) -> Unit = {},
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    query: String,
    results: List<ContactSummary>,
    callbacks: SearchCallbacks,
    searching: Boolean = false,
    controller: AppController? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val fieldFocus = remember { FocusRequester() }
    val resultsFocus = remember { FocusRequester() }
    val imeVisible = WindowInsets.isImeVisible
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var fieldValue by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(query, selection = TextRange(query.length)))
    }
    var fieldFocused by remember { mutableStateOf(false) }
    var resultsFocused by remember { mutableStateOf(false) }
    var focusArea by rememberSaveable { mutableIntStateOf(0) }
    val owner = remember { Any() }
    val selectedResult = results.getOrNull(selected)
    val selectedPhone = selectedResult?.primaryPhone
    val indexById = remember(results) {
        results.mapIndexed { index, contact -> contact.id to index }.toMap()
    }
    val latestSelected by rememberUpdatedState(selectedResult)
    val latestResultsFocused by rememberUpdatedState(resultsFocused)
    val latestCallbacks by rememberUpdatedState(callbacks)

    LaunchedEffect(query) {
        if (fieldValue.text != query) {
            fieldValue = TextFieldValue(query, selection = TextRange(query.length))
        }
    }

    fun replaceQuery(text: String) {
        fieldValue = TextFieldValue(text, selection = TextRange(text.length))
        latestCallbacks.onQueryChange(text)
    }

    fun appendDigit(digit: Char) {
        val text = fieldValue.text + digit
        fieldValue = TextFieldValue(text, selection = TextRange(text.length))
        latestCallbacks.onAppend(digit.toString())
    }

    var entered by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!entered) {
            entered = true
            fieldFocus.requestFocus()
            keyboard?.show()
        } else if (focusArea == 1 && query.isNotBlank()) {
            resultsFocus.requestFocus()
        } else {
            fieldFocus.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(results.size) {
        if (selected !in results.indices) selected = 0
    }

    fun hideIme() {
        keyboard?.hide()
    }

    fun moveToResults() {
        focusArea = 1
        hideIme()
        resultsFocus.requestFocus()
    }

    fun moveToField() {
        focusArea = 0
        fieldFocus.requestFocus()
    }

    DisposableEffect(controller) {
        controller?.setKeyOverride(owner) { key ->
            if (!latestResultsFocused) return@setKeyOverride false
            when (key) {
                HardwareKey.Call -> latestSelected?.let { contact ->
                    ContactIntents.dial(context, contact.primaryPhone ?: return@setKeyOverride false)
                    true
                } ?: false

                HardwareKey.Star -> latestSelected?.let {
                    latestCallbacks.onActions(it.id)
                    true
                } ?: false

                HardwareKey.Pound -> false
            }
        }
        onDispose {
            controller?.clearKeyOverride(owner)
            controller?.hardwareShortcutsEnabled = true
        }
    }

    // MainActivity consumes a digit in dispatch whenever a handler is installed,
    // so keep one only while the field owns focus. Moving Down to the results
    // releases it, letting digits reach DpadList's 1-9 shortcuts instead.
    DisposableEffect(controller, fieldFocused) {
        if (fieldFocused) {
            controller?.setDigitHandler(owner) { digit ->
                appendDigit(digit)
                true
            }
        } else {
            controller?.clearDigitHandler(owner)
        }
        onDispose { controller?.clearDigitHandler(owner) }
    }

    BackHandler {
        when {
            imeVisible -> hideIme()
            resultsFocused -> moveToField()
            else -> latestCallbacks.onClose()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("search-screen"),
    ) {
        ScreenHeader(title = stringResource(R.string.title_search))
        OutlinedTextField(
            value = fieldValue,
            onValueChange = { value ->
                fieldValue = value
                latestCallbacks.onQueryChange(value.text)
            },
            singleLine = true,
            label = { Text(stringResource(R.string.search_label)) },
            placeholder = { Text(stringResource(R.string.search_placeholder)) },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Search,
            ),
            keyboardActions = KeyboardActions(onSearch = { moveToResults() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .focusRequester(fieldFocus)
                .onFocusChanged { focusState ->
                    fieldFocused = focusState.isFocused
                    if (focusState.isFocused) focusArea = 0
                    controller?.hardwareShortcutsEnabled = !focusState.isFocused
                }
                .onPreviewKeyEvent { event ->
                    val digit = event.nativeKeyEvent.literalDigitChar()
                    if (digit != null) {
                        // Consume press and release so a T9 IME never turns the
                        // search digit into a letter.
                        if (event.type == KeyEventType.KeyDown &&
                            isInitialPress(event.nativeKeyEvent.repeatCount)
                        ) {
                            replaceQuery(fieldValue.text + digit)
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (event.key == Key.Back && fieldValue.text.isNotEmpty()) {
                        // Back is the erase key, as the hint bar and a TT9
                        // backspace mapping promise. Drop one character and
                        // keep the IME and BackHandler out of it; once the
                        // field is empty Back falls through to hide the
                        // keyboard and then close Search.
                        if (event.type == KeyEventType.KeyDown &&
                            isInitialPress(event.nativeKeyEvent.repeatCount)
                        ) {
                            replaceQuery(fieldValue.text.dropLast(1))
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionDown -> {
                            moveToResults()
                            true
                        }

                        Key.DirectionCenter, Key.Enter -> {
                            if (isInitialPress(event.nativeKeyEvent.repeatCount)) {
                                moveToResults()
                            }
                            true
                        }

                        else -> false
                    }
                }
                .testTag("search-field"),
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            DpadList(
                items = results,
                keyOf = { it.id },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = { callbacks.onOpen(it.id) },
                focusRequester = resultsFocus,
                autoFocus = false,
                wrapUp = false,
                numberedItems = minOf(results.size, 9),
                onVerticalMove = { index, down ->
                    if (!down && index == 0) {
                        moveToField()
                        true
                    } else {
                        false
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { focusState ->
                        resultsFocused = focusState.isFocused
                        if (focusState.isFocused) {
                            focusArea = 1
                            controller?.hardwareShortcutsEnabled = true
                        }
                    }
                    .testTag("search-results"),
                row = { contact, focused ->
                    ContactRow(
                        contact = contact,
                        index = indexById[contact.id] ?: 0,
                        focused = focused,
                        onClick = { callbacks.onOpen(contact.id) },
                    )
                },
            )

            when {
                searching -> CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).testTag("search-loading"),
                )

                results.isEmpty() -> EmptyState(
                    title = stringResource(
                        if (query.isBlank()) R.string.search_start else R.string.search_empty,
                    ),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }

        HintBar(
            hints = if (fieldFocused || !resultsFocused) {
                buildList {
                    add(Hint("▼", stringResource(R.string.hint_results), ::moveToResults))
                    if (fieldValue.text.isNotEmpty()) {
                        add(
                            Hint(
                                "Back",
                                stringResource(R.string.hint_erase),
                                { replaceQuery(fieldValue.text.dropLast(1)) },
                            ),
                        )
                    }
                }
            } else {
                buildList {
                    if (selectedResult != null) {
                        add(
                            Hint(
                                "OK",
                                stringResource(R.string.hint_open),
                                { callbacks.onOpen(selectedResult.id) },
                            ),
                        )
                    }
                    if (selectedPhone != null) {
                        add(
                            Hint(
                                "Call",
                                stringResource(R.string.hint_dial),
                                { ContactIntents.dial(context, selectedPhone) },
                            ),
                        )
                    }
                    if (selectedResult != null) {
                        add(
                            Hint(
                                "*",
                                stringResource(R.string.hint_actions),
                                { callbacks.onActions(selectedResult.id) },
                            ),
                        )
                    }
                    add(Hint("Back", stringResource(R.string.hint_field), ::moveToField))
                }
            },
        )
    }
}

@Composable
fun SearchRoute(
    viewModel: ContactsViewModel,
    navigator: Navigator,
    controller: AppController,
) {
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val results by viewModel.searchResults.collectAsStateWithLifecycle()
    SearchScreen(
        query = query,
        results = results,
        callbacks = SearchCallbacks(
            onQueryChange = viewModel::setQuery,
            onOpen = { id ->
                navigator.push(Screen.Detail(id, results.firstOrNull { it.id == id }?.lookupKey))
            },
            onActions = { id ->
                navigator.push(Screen.Actions(id, results.firstOrNull { it.id == id }?.lookupKey))
            },
            onClose = {
                viewModel.setQuery("")
                navigator.pop()
            },
            onAppend = viewModel::appendQuery,
        ),
        controller = controller,
    )
}
