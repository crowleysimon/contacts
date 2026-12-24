package com.crowleysimon.contacts.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.crowleysimon.contacts.ui.nav.AppController
import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import com.crowleysimon.contacts.ui.nav.saveKey
import com.crowleysimon.contacts.ui.screens.actions.ActionsRoute
import com.crowleysimon.contacts.ui.screens.detail.DetailRoute
import com.crowleysimon.contacts.ui.screens.edit.EditRoute
import com.crowleysimon.contacts.ui.screens.home.HomeRoute
import com.crowleysimon.contacts.ui.screens.permission.PermissionScreen
import com.crowleysimon.contacts.ui.screens.search.SearchRoute

/** The app-wide controller, provided once in MainActivity. */
val LocalAppController = staticCompositionLocalOf<AppController> { error("No app controller") }

/**
 * Whether contact writes are allowed, kept live by [ContactsRoot]. Null means
 * the screen is composed on its own (a preview or a test), so it checks the
 * context's WRITE_CONTACTS grant directly.
 */
val LocalCanWriteContacts = compositionLocalOf<Boolean?> { null }

@Composable
fun ContactsRoot(
    navigator: Navigator,
    controller: AppController,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val viewModel: ContactsViewModel = hiltViewModel()
    var granted by remember { mutableStateOf(context.hasReadContacts()) }
    var writable by remember { mutableStateOf(context.hasWriteContacts()) }
    var asked by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        asked = true
        val now = context.hasReadContacts()
        if (now && !granted) viewModel.refresh()
        granted = now
        writable = context.hasWriteContacts()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val now = context.hasReadContacts()
                if (now != granted) {
                    if (now) viewModel.refresh()
                    granted = now
                }
                writable = context.hasWriteContacts()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                ),
            ),
    ) {
        if (!granted) {
            PermissionScreen(
                denied = asked,
                onRequest = {
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_CONTACTS,
                            Manifest.permission.WRITE_CONTACTS,
                        ),
                    )
                },
                onOpenSettings = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null),
                        ),
                    )
                },
                onExit = { (context as? Activity)?.finish() },
                controller = controller,
            )
        } else {
            CompositionLocalProvider(LocalCanWriteContacts provides writable) {
                ContactsShell(
                    navigator = navigator,
                    controller = controller,
                    viewModel = viewModel,
                )
            }
        }
    }
}

@Composable
private fun ContactsShell(
    navigator: Navigator,
    controller: AppController,
    viewModel: ContactsViewModel,
) {
    BackHandler(enabled = navigator.canGoBack) { navigator.pop() }

    val stateHolder = rememberSaveableStateHolder()
    DisposableEffect(navigator, stateHolder) {
        navigator.onPop = { popped ->
            stateHolder.removeState(popped.saveKey())
            if (popped is Screen.Edit && popped.id != null) {
                // A created contact may have been rebound before the pop. Its
                // operation UUID belongs only to the retired creation editor.
                stateHolder.removeState(Screen.Edit(null, popped.lookupKey).saveKey())
            }
        }
        onDispose { navigator.onPop = null }
    }

    when (val screen = navigator.current) {
        Screen.Home -> stateHolder.SaveableStateProvider(screen.saveKey()) {
            HomeRoute(viewModel = viewModel, navigator = navigator, controller = controller)
        }

        Screen.Search -> stateHolder.SaveableStateProvider(screen.saveKey()) {
            SearchRoute(viewModel = viewModel, navigator = navigator, controller = controller)
        }

        is Screen.Detail -> stateHolder.SaveableStateProvider(screen.saveKey()) {
            DetailRoute(
                id = screen.id,
                lookupKey = screen.lookupKey,
                viewModel = viewModel,
                navigator = navigator,
                controller = controller,
            )
        }

        is Screen.Edit -> stateHolder.SaveableStateProvider(screen.saveKey()) {
            EditRoute(
                id = screen.id,
                lookupKey = screen.lookupKey,
                viewModel = viewModel,
                navigator = navigator,
                controller = controller,
            )
        }

        is Screen.Actions -> stateHolder.SaveableStateProvider(screen.saveKey()) {
            ActionsRoute(
                id = screen.id,
                lookupKey = screen.lookupKey,
                viewModel = viewModel,
                navigator = navigator,
                controller = controller,
            )
        }
    }
}

private fun android.content.Context.hasReadContacts(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) ==
        PackageManager.PERMISSION_GRANTED

internal fun android.content.Context.hasWriteContacts(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CONTACTS) ==
        PackageManager.PERMISSION_GRANTED
