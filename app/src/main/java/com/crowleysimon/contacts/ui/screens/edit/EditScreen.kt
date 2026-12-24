package com.crowleysimon.contacts.ui.screens.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.contacts.R
import com.crowleysimon.contacts.data.Contact
import com.crowleysimon.contacts.data.ContactDraft
import com.crowleysimon.contacts.data.ContactDraftValues
import com.crowleysimon.contacts.ui.ContactUiState
import com.crowleysimon.contacts.ui.ContactsViewModel
import com.crowleysimon.contacts.ui.LocalCanWriteContacts
import com.crowleysimon.contacts.ui.components.EditField
import com.crowleysimon.contacts.ui.components.insertLiteralDigit
import com.crowleysimon.contacts.ui.components.literalDigitChar
import com.crowleysimon.contacts.ui.hasWriteContacts
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import java.util.UUID
import com.crowleysimon.contacts.ui.MutationCompletion
import com.crowleysimon.family.ui.components.ConfirmDialog
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.literalDigit

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditScreen(
    existing: Contact?,
    restoredDraft: ContactDraft? = null,
    loading: Boolean,
    missing: Boolean,
    save: (ContactDraft) -> Unit,
    onSaved: () -> Unit,
    saving: Boolean = false,
    saveError: Boolean = false,
    saved: Boolean = false,
    identityResolving: Boolean = false,
    onRetryIdentity: () -> Unit = {},
    onBack: () -> Unit,
    /** Consult live route state at the native exit, not a previous UI frame. */
    canNavigateBack: () -> Boolean = { true },
    controller: AppController? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.isImeVisible
    val contextCanWrite = remember(context) { context.hasWriteContacts() }
    val canWrite = LocalCanWriteContacts.current ?: contextCanWrite
    // The draft and its baselines survive process death; otherwise the restored
    // Edit destination would round-trip to a blank form.
    var initialized by rememberSaveable { mutableStateOf(existing == null && restoredDraft == null && !loading) }
    var name by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(""))
    }
    var phone by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(""))
    }
    var email by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(""))
    }
    var note by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(""))
    }
    var initialName by rememberSaveable { mutableStateOf("") }
    var initialPhone by rememberSaveable { mutableStateOf("") }
    var initialEmail by rememberSaveable { mutableStateOf("") }
    var initialNote by rememberSaveable { mutableStateOf("") }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var focusedField by rememberSaveable { mutableIntStateOf(0) }
    var focusedFields by remember { mutableStateOf(emptySet<Int>()) }

    val focusRequesters = remember { List(4) { FocusRequester() } }
    val owner = remember { Any() }

    LaunchedEffect(restoredDraft) {
        if (!initialized && restoredDraft != null) {
            name = TextFieldValue(restoredDraft.name)
            phone = TextFieldValue(restoredDraft.phone)
            email = TextFieldValue(restoredDraft.email)
            note = TextFieldValue(restoredDraft.note)
            val baseline = restoredDraft.original
            initialName = baseline?.name ?: existing?.displayName.orEmpty()
            initialPhone = baseline?.phone ?: existing?.primaryPhone?.number.orEmpty()
            initialEmail = baseline?.email ?: existing?.emails?.firstOrNull()?.address.orEmpty()
            initialNote = baseline?.note ?: existing?.note.orEmpty()
            initialized = true
        }
    }

    LaunchedEffect(existing?.id) {
        if (!initialized && existing != null) {
            // Prefilled fields select the seed so the first key replaces the
            // old value instead of splicing into it.
            fun prefilled(text: String) =
                TextFieldValue(text, selection = TextRange(0, text.length))
            name = prefilled(existing.displayName)
            phone = prefilled(existing.primaryPhone?.number.orEmpty())
            email = prefilled(existing.emails.firstOrNull()?.address.orEmpty())
            note = prefilled(existing.note.orEmpty())
            initialName = existing.displayName
            initialPhone = existing.primaryPhone?.number.orEmpty()
            initialEmail = existing.emails.firstOrNull()?.address.orEmpty()
            initialNote = existing.note.orEmpty()
            initialized = true
        }
    }

    LaunchedEffect(saved) {
        if (saved) {
            initialName = name.text
            initialPhone = phone.text
            initialEmail = email.text
            initialNote = note.text
            onSaved()
        }
    }

    LaunchedEffect(loading, initialized) {
        // A restored editor starts on the Loading frame, before the field rows
        // are composed, so wait for them and refocus the field that had focus.
        if (initialized && !loading && !missing) {
            focusRequesters[focusedField.coerceIn(0, focusRequesters.lastIndex)]
                .requestFocus()
        }
    }

    fun draftIsDirty(): Boolean = if (existing == null) {
        name.text.isNotBlank() || phone.text.isNotBlank() ||
            email.text.isNotBlank() || note.text.isNotBlank()
    } else {
        name.text != initialName || phone.text != initialPhone ||
            email.text != initialEmail || note.text != initialNote
    }

    val dirty = draftIsDirty()

    fun saveNow() {
        if (saving) return
        if (!canWrite) return
        val draft = ContactDraft(
            name.text,
            phone.text,
            email.text,
            note.text,
            source = existing?.editSource ?: restoredDraft?.source,
            original = existing?.let {
                ContactDraftValues(initialName, initialPhone, initialEmail, initialNote)
            },
        ).normalized()
        if (existing != null && identityResolving) {
            // Keep the editable draft, but let the ViewModel expose its safe
            // resolution no-op. A restored aggregate cannot authorize an edit.
            save(draft)
            return
        }
        if (!draft.isSavable()) {
            errorRes = R.string.edit_error_name_or_phone
            return
        }
        if (existing?.readOnly == true) {
            errorRes = R.string.edit_error_read_only
            return
        }
        if (draft.editsReadOnlyValue()) {
            errorRes = R.string.edit_error_read_only_value
            return
        }
        errorRes = null
        save(draft)
    }

    LaunchedEffect(name.text, phone.text, errorRes) {
        if (errorRes == R.string.edit_error_name_or_phone &&
            ContactDraft(name.text, phone.text, email.text, note.text).normalized().isSavable()
        ) {
            errorRes = null
        }
    }

    fun setFieldFocused(index: Int, focused: Boolean) {
        focusedFields = if (focused) focusedFields + index else focusedFields - index
        if (focused) focusedField = index
    }

    fun eraseFocusedField() {
        when (focusedField) {
            0 -> name = name.dropLastChar()
            1 -> phone = phone.dropLastChar()
            2 -> email = email.dropLastChar()
            3 -> note = note.dropLastChar()
        }
    }

    val latestSave by rememberUpdatedState(::saveNow)
    DisposableEffect(controller, name, phone, email, note, saving, existing?.readOnly, identityResolving) {
        controller?.setKeyOverride(owner) { key ->
            when (key) {
                HardwareKey.Call -> {
                    latestSave()
                    true
                }

                HardwareKey.Star, HardwareKey.Pound -> false
            }
        }
        onDispose { controller?.clearKeyOverride(owner) }
    }

    val latestInsertDigit by rememberUpdatedState<(Char) -> Unit> { digit ->
        when (focusedField) {
            0 -> name = name.insertLiteralDigit(digit)
            1 -> phone = phone.insertLiteralDigit(digit)
            2 -> email = email.insertLiteralDigit(digit)
            3 -> note = note.insertLiteralDigit(digit)
        }
    }
    DisposableEffect(controller, discard, focusedFields) {
        if (!discard && focusedFields.isNotEmpty()) {
            controller?.setDigitHandler(owner) { digit ->
                latestInsertDigit(digit)
                true
            }
        } else {
            controller?.clearDigitHandler(owner)
        }
        onDispose { controller?.clearDigitHandler(owner) }
    }

    BackHandler {
        if (saving || !canNavigateBack()) return@BackHandler
        if (draftIsDirty()) discard = true else onBack()
    }

    LaunchedEffect(discard, focusedFields) {
        controller?.hardwareShortcutsEnabled = !discard && focusedFields.isEmpty()
    }
    DisposableEffect(controller) {
        onDispose { controller?.hardwareShortcutsEnabled = true }
    }

    Column(modifier = modifier.fillMaxSize().testTag("edit-screen")) {
        ScreenHeader(
            title = stringResource(
                if (existing == null) R.string.title_new_contact else R.string.title_edit_contact,
            ),
            subtitle = existing?.displayName?.takeIf { it.isNotBlank() },
        )
        when {
            loading -> Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).testTag("edit-loading"),
                )
            }

            missing -> EmptyState(
                title = stringResource(R.string.detail_not_found),
                modifier = Modifier.weight(1f),
            )

            !initialized -> Box(modifier = Modifier.weight(1f).fillMaxWidth())

            else -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        // A T9 IME sees hardware key events before the window's
                        // dispatchKeyEvent, so a digit handler there loses the
                        // key to the IME's letter mapping. The pre-IME stage is
                        // ahead of the IME; claim the digits here so 7/5/8 stay
                        // digits instead of becoming "Pp".
                        .onPreInterceptKeyBeforeSoftKeyboard { event ->
                            val digit = event.nativeKeyEvent.literalDigitChar()
                                ?: event.key.literalDigit()
                            if (digit == null) return@onPreInterceptKeyBeforeSoftKeyboard false
                            if (event.type == KeyEventType.KeyDown &&
                                event.nativeKeyEvent.repeatCount == 0
                            ) {
                                latestInsertDigit(digit)
                            }
                            true
                        }
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                ) {
                    if (!canWrite) {
                        Text(
                            text = stringResource(R.string.edit_write_denied),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(horizontal = 20.dp, vertical = 6.dp)
                                .testTag("edit-write-denied"),
                        )
                    }
                    if (identityResolving) {
                        Text(
                            text = stringResource(R.string.contact_resolving),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(horizontal = 20.dp, vertical = 6.dp)
                                .testTag("contact-resolving"),
                        )
                    }
                    (errorRes ?: if (saveError) R.string.edit_error_save else null)?.let { res ->
                        Text(
                            text = stringResource(res),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp).testTag("edit-validation-error"),
                        )
                    }
                    EditField(
                        label = stringResource(R.string.field_name),
                        value = name,
                        onValueChange = { name = it },
                        focusRequester = focusRequesters[0],
                        onMoveFocus = { delta ->
                            focusRequesters[(0 + delta).coerceIn(0, focusRequesters.lastIndex)]
                                .requestFocus()
                        },
                        onDone = ::saveNow,
                        onFocused = { setFieldFocused(0, it) },
                        testTag = "field-name",
                    )
                    EditField(
                        label = stringResource(R.string.field_phone),
                        value = phone,
                        onValueChange = { phone = it },
                        focusRequester = focusRequesters[1],
                        onMoveFocus = { delta ->
                            focusRequesters[(1 + delta).coerceIn(0, focusRequesters.lastIndex)]
                                .requestFocus()
                        },
                        onDone = ::saveNow,
                        numeric = true,
                        keyboardType = KeyboardType.Phone,
                        onFocused = { setFieldFocused(1, it) },
                        testTag = "field-phone",
                    )
                    EditField(
                        label = stringResource(R.string.field_email),
                        value = email,
                        onValueChange = { email = it },
                        focusRequester = focusRequesters[2],
                        onMoveFocus = { delta ->
                            focusRequesters[(2 + delta).coerceIn(0, focusRequesters.lastIndex)]
                                .requestFocus()
                        },
                        onDone = ::saveNow,
                        keyboardType = KeyboardType.Email,
                        onFocused = { setFieldFocused(2, it) },
                        testTag = "field-email",
                    )
                    EditField(
                        label = stringResource(R.string.field_note),
                        value = note,
                        onValueChange = { note = it },
                        focusRequester = focusRequesters[3],
                        onMoveFocus = { delta ->
                            focusRequesters[(3 + delta).coerceIn(0, focusRequesters.lastIndex)]
                                .requestFocus()
                        },
                        onDone = ::saveNow,
                        onFocused = { setFieldFocused(3, it) },
                        testTag = "field-note",
                    )
                }
            }
        }
        HintBar(
            hints = if (loading || missing || !initialized) {
                emptyList()
            } else {
                buildList {
                    if (canWrite && !identityResolving) {
                        add(Hint("OK", stringResource(R.string.hint_save), ::saveNow))
                    } else if (identityResolving) {
                        add(Hint("Retry", stringResource(R.string.hint_retry), onRetryIdentity))
                    }
                    add(
                        editBackHint(
                            imeVisible = imeVisible,
                            focusedFieldHasText = focusedFieldText(
                                focusedField = focusedField,
                                name = name,
                                phone = phone,
                                email = email,
                                note = note,
                            ).isNotEmpty(),
                            dirty = dirty,
                            onErase = ::eraseFocusedField,
                            onHideKeyboard = { keyboard?.hide() },
                            onBack = {
                                if (canNavigateBack()) {
                                    if (dirty) discard = true else onBack()
                                }
                            },
                        ),
                    )
                }
            },
        )
    }

    if (discard) {
        ConfirmDialog(
            title = stringResource(R.string.edit_discard_title),
            message = stringResource(R.string.edit_discard_message),
            confirmLabel = stringResource(R.string.edit_discard_confirm),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                if (canNavigateBack()) {
                    discard = false
                    onBack()
                }
            },
            onDismiss = { discard = false },
        )
    }
}

@Composable
private fun editBackHint(
    imeVisible: Boolean,
    focusedFieldHasText: Boolean,
    dirty: Boolean,
    onErase: () -> Unit,
    onHideKeyboard: () -> Unit,
    onBack: () -> Unit,
): Hint = when {
    imeVisible && focusedFieldHasText -> Hint("Back", stringResource(R.string.hint_erase), onErase)
    imeVisible -> Hint("Back", stringResource(R.string.hint_hide_keyboard), onHideKeyboard)
    else -> Hint(
        "Back",
        stringResource(if (dirty) R.string.edit_discard_confirm else R.string.hint_back),
        onBack,
    )
}

private fun focusedFieldText(
    focusedField: Int,
    name: TextFieldValue,
    phone: TextFieldValue,
    email: TextFieldValue,
    note: TextFieldValue,
): String = when (focusedField) {
    0 -> name.text
    1 -> phone.text
    2 -> email.text
    3 -> note.text
    else -> ""
}

private fun TextFieldValue.dropLastChar(): TextFieldValue {
    if (text.isEmpty()) return this
    val updated = text.dropLast(1)
    return TextFieldValue(updated, selection = TextRange(updated.length))
}

@Composable
fun EditRoute(
    id: Long?,
    lookupKey: String? = null,
    viewModel: ContactsViewModel,
    navigator: Navigator,
    controller: AppController,
) {
    val mutation by viewModel.mutationState.collectAsStateWithLifecycle()
    val pendingDraft by viewModel.pendingSaveDraft.collectAsStateWithLifecycle()
    val pendingId by viewModel.pendingSaveId.collectAsStateWithLifecycle()
    val saveOperationId = rememberSaveable(id, lookupKey) { UUID.randomUUID().toString() }
    LaunchedEffect(mutation) {
        // Only the editor that submitted this operation may consume its result.
        // An older editor's Saved value must not navigate a newly opened editor.
        if (mutation.completion == MutationCompletion.Saved &&
            mutation.operationId != null && mutation.operationId == saveOperationId
        ) {
            val current = navigator.current as? Screen.Edit
            if (current?.id == id || (id == null && current?.id == mutation.savedId)) {
                mutation.savedId?.let { navigator.updateCurrentContactId(it) }
                viewModel.clearMutation()
                navigator.pop()
            }
        }
    }
    fun onBack() {
        // Compose may not have delivered inFlight before a hardware Back event.
        // Never abandon a submitted provider request or pop on a stale flag.
        if (viewModel.mutationState.value.inFlight) return
        viewModel.abandonSave(id)
        navigator.pop()
    }
    if (id == null) {
        EditScreen(
            existing = null,
            restoredDraft = pendingDraft?.takeIf { pendingId == 0L },
            loading = false,
            missing = false,
            save = { draft ->
                viewModel.save(null, draft.copy(operationId = saveOperationId))
            },
            saving = mutation.inFlight,
            saveError = mutation.error,
            saved = mutation.completion == MutationCompletion.Saved && mutation.operationId == saveOperationId,
            onSaved = {},
            onBack = ::onBack,
            canNavigateBack = { !viewModel.mutationState.value.inFlight },
            controller = controller,
        )
    } else {
        val snapshot = viewModel.savedContact(id, lookupKey)
        val state by remember(id, lookupKey) { viewModel.contactState(id, lookupKey) }
            .collectAsStateWithLifecycle(
                initialValue = snapshot ?: ContactUiState.Loading,
            )
        val contact = (state as? ContactUiState.Loaded)?.contact
        LaunchedEffect(state) {
            val loaded = state as? ContactUiState.Loaded
            val resolved = loaded?.contact?.takeIf { !loaded.restored }
            if (resolved != null) {
                // Cached content is for display only; pending writes require a fresh lookup result.
                if (pendingId == id && pendingDraft != null) viewModel.resumePendingEdit(id, lookupKey, resolved)

                navigator.reconcileContact(id, lookupKey, resolved.id, resolved.lookupKey)
            }
        }
        EditScreen(
            existing = contact,
            restoredDraft = pendingDraft?.takeIf { pendingId == id },
            loading = state is ContactUiState.Loading && contact == null,
            missing = state is ContactUiState.Missing && contact == null,
            save = { draft ->
                viewModel.save(
                    contact?.id ?: id,
                    draft.copy(operationId = saveOperationId),
                    contact?.lookupKey ?: lookupKey,
                )
            },
            saving = mutation.inFlight,
            saveError = mutation.error,
            saved = mutation.completion == MutationCompletion.Saved && mutation.operationId == saveOperationId,
            onSaved = {},
            identityResolving = (state as? ContactUiState.Loaded)?.restored == true || mutation.resolving,
            onRetryIdentity = viewModel::refresh,
            onBack = ::onBack,
            canNavigateBack = { !viewModel.mutationState.value.inFlight },
            controller = controller,
        )
    }
}
