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
    data class Detail(val id: Long, val lookupKey: String? = null) : Screen
    data class Edit(val id: Long?, val lookupKey: String? = null) : Screen
    data class Actions(val id: Long, val lookupKey: String? = null) : Screen
}

/** Stable key for per-entry saveable state (focus/selection memory). */
fun Screen.saveKey(): String = when (this) {
    Screen.Home -> "home"
    Screen.Search -> "search"
    is Screen.Detail -> "detail:$id:${lookupKey.orEmpty()}"
    is Screen.Edit -> "edit:${id ?: "new"}:${lookupKey.orEmpty()}"
    is Screen.Actions -> "actions:$id:${lookupKey.orEmpty()}"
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

    /** Resolve a restored create in place before popping its destination. */
    fun updateCurrentContactId(id: Long) {
        stack[stack.lastIndex] = when (val screen = current) {
            is Screen.Edit -> screen.copy(id = id)
            is Screen.Detail -> screen.copy(id = id)
            is Screen.Actions -> screen.copy(id = id)
            else -> screen
        }
    }

    fun saveState(outState: Bundle) {
        outState.putParcelableArrayList(
            KEY_ENTRIES,
            ArrayList(stack.map(::screenBundle)),
        )
    }

    /** Reconcile an aggregate ID resolved through Contacts.getLookupUri. */
    fun reconcileContact(oldId: Long, oldLookupKey: String?, newId: Long, newLookupKey: String?) {
        stack.forEachIndexed { index, screen ->
            stack[index] = when (screen) {
                is Screen.Detail -> if (screen.id == oldId) screen.copy(id = newId, lookupKey = newLookupKey) else screen
                is Screen.Edit -> if (screen.id == oldId) screen.copy(id = newId, lookupKey = newLookupKey) else screen
                is Screen.Actions -> if (screen.id == oldId) screen.copy(id = newId, lookupKey = newLookupKey) else screen
                else -> screen
            }
        }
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
                putString(KEY_LOOKUP, screen.lookupKey)
            }

            is Screen.Edit -> {
                putString(KEY_TYPE, TYPE_EDIT)
                if (screen.id != null) putLong(KEY_ID, screen.id)
                putString(KEY_LOOKUP, screen.lookupKey)
            }

            is Screen.Actions -> {
                putString(KEY_TYPE, TYPE_ACTIONS)
                putLong(KEY_ID, screen.id)
                putString(KEY_LOOKUP, screen.lookupKey)
            }
        }
    }

    private fun Bundle.toScreen(): Screen? = when (getString(KEY_TYPE)) {
        TYPE_HOME -> Screen.Home
        TYPE_SEARCH -> Screen.Search
        TYPE_DETAIL -> Screen.Detail(getLong(KEY_ID), getString(KEY_LOOKUP))
        TYPE_EDIT -> Screen.Edit(
            if (containsKey(KEY_ID)) getLong(KEY_ID) else null,
            getString(KEY_LOOKUP),
        )
        TYPE_ACTIONS -> Screen.Actions(getLong(KEY_ID), getString(KEY_LOOKUP))
        else -> null
    }

    private companion object {
        const val KEY_ENTRIES = "contacts.nav.entries"
        const val KEY_TYPE = "type"
        const val KEY_ID = "id"
        const val KEY_LOOKUP = "lookup"
        const val TYPE_HOME = "home"
        const val TYPE_SEARCH = "search"
        const val TYPE_DETAIL = "detail"
        const val TYPE_EDIT = "edit"
        const val TYPE_ACTIONS = "actions"
    }
}
