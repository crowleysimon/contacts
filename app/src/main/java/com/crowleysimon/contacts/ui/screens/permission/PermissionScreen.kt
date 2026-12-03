package com.crowleysimon.contacts.ui.screens.permission

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.crowleysimon.contacts.R
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.HardwareKey
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.isInitialPress

@Composable
fun PermissionScreen(
    denied: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit,
    onExit: () -> Unit,
    controller: AppController? = null,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val owner = remember { Any() }
    val action = if (denied) onOpenSettings else onRequest

    BackHandler { onExit() }
    LaunchedEffect(denied) { focusRequester.requestFocus() }

    DisposableEffect(controller, denied) {
        controller?.setKeyOverride(owner) { key ->
            when (key) {
                HardwareKey.Call -> {
                    action()
                    true
                }

                HardwareKey.Star -> {
                    onOpenSettings()
                    true
                }

                HardwareKey.Pound -> false
            }
        }
        onDispose { controller?.clearKeyOverride(owner) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("permission-screen")
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter -> {
                        if (isInitialPress(event.nativeKeyEvent.repeatCount)) action()
                        true
                    }

                    Key.Multiply -> {
                        if (isInitialPress(event.nativeKeyEvent.repeatCount)) onOpenSettings()
                        true
                    }

                    else -> false
                }
            },
    ) {
        ScreenHeader(title = stringResource(R.string.title_contacts))
        Column(modifier = Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(
                text = stringResource(
                    if (denied) R.string.permission_denied_title else R.string.permission_title,
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(
                    if (denied) R.string.permission_denied_body else R.string.permission_body,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HintBar(
            hints = listOf(
                Hint(
                    "OK",
                    stringResource(
                        if (denied) R.string.permission_open_settings else R.string.permission_grant,
                    ),
                    action,
                ),
                Hint(
                    "Call",
                    stringResource(
                        if (denied) R.string.permission_open_settings else R.string.permission_grant,
                    ),
                    action,
                ),
                Hint("*", stringResource(R.string.permission_open_settings), onOpenSettings),
            ),
        )
    }
}
