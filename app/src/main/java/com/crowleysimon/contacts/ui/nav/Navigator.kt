package com.crowleysimon.contacts.ui.nav

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import javax.inject.Inject
import javax.inject.Singleton

sealed interface Screen {
    data object Home : Screen
    data object Search : Screen
    data class Detail(val id: Long) : Screen
    data class Edit(val id: Long?) : Screen
    data class Actions(val id: Long) : Screen
}

/** Stable key for per-entry saveable state (focus/selection memory). */
fun Screen.saveKey(): String = when (this) {
    Screen.Home -> "home"
    Screen.Search -> "search"
    is Screen.Detail -> "detail:$id"
    is Screen.Edit -> "edit:${id ?: "new"}"
    is Screen.Actions -> "actions:$id"
}

@Singleton
class Navigator @Inject constructor() {
    private val stack: SnapshotStateList<Screen> = mutableStateListOf(Screen.Home)

    /** Called for each screen removed by [pop] or [popToRoot]. */
    var onPop: ((Screen) -> Unit)? = null

    val current: Screen get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1

    fun push(screen: Screen) {
        stack.add(screen)
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        val popped = stack.removeAt(stack.lastIndex)
        onPop?.invoke(popped)
        return true
    }

    fun popToRoot() {
        while (stack.size > 1) {
            val popped = stack.removeAt(stack.lastIndex)
            onPop?.invoke(popped)
        }
    }

    fun saveState(outState: Bundle) {
        outState.putParcelableArrayList(
            KEY_ENTRIES,
            ArrayList(stack.map(::screenBundle)),
        )
    }

    fun restoreState(savedState: Bundle?) {
        if (savedState == null) return
        val entries = savedState.getParcelableArrayList(KEY_ENTRIES, Bundle::class.java)
            ?: return
        val screens = entries.mapNotNull { it.toScreen() }
        if (screens.size != entries.size || screens.firstOrNull() != Screen.Home) return
        stack.clear()
        stack.addAll(screens)
    }

    private fun screenBundle(screen: Screen): Bundle = Bundle().apply {
        when (screen) {
            Screen.Home -> putString(KEY_TYPE, TYPE_HOME)
            Screen.Search -> putString(KEY_TYPE, TYPE_SEARCH)
            is Screen.Detail -> {
                putString(KEY_TYPE, TYPE_DETAIL)
                putLong(KEY_ID, screen.id)
            }

            is Screen.Edit -> {
                putString(KEY_TYPE, TYPE_EDIT)
                if (screen.id != null) putLong(KEY_ID, screen.id)
            }

            is Screen.Actions -> {
                putString(KEY_TYPE, TYPE_ACTIONS)
                putLong(KEY_ID, screen.id)
            }
        }
    }

    private fun Bundle.toScreen(): Screen? = when (getString(KEY_TYPE)) {
        TYPE_HOME -> Screen.Home
        TYPE_SEARCH -> Screen.Search
        TYPE_DETAIL -> Screen.Detail(getLong(KEY_ID))
        TYPE_EDIT -> Screen.Edit(if (containsKey(KEY_ID)) getLong(KEY_ID) else null)
        TYPE_ACTIONS -> Screen.Actions(getLong(KEY_ID))
        else -> null
    }

    private companion object {
        const val KEY_ENTRIES = "contacts.nav.entries"
        const val KEY_TYPE = "type"
        const val KEY_ID = "id"
        const val TYPE_HOME = "home"
        const val TYPE_SEARCH = "search"
        const val TYPE_DETAIL = "detail"
        const val TYPE_EDIT = "edit"
        const val TYPE_ACTIONS = "actions"
    }
}
