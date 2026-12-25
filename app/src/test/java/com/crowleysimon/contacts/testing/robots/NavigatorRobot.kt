package com.crowleysimon.contacts.testing.robots

import com.crowleysimon.contacts.ui.nav.Navigator
import com.crowleysimon.contacts.ui.nav.Screen
import org.junit.Assert.assertEquals

/** Keeps route expectations readable without hiding them inside screen transitions. */
class NavigatorRobot(private val navigator: Navigator) {
    fun assertHome() = assertEquals(Screen.Home, navigator.current)

    fun assertDetail(id: Long) = assertEquals(Screen.Detail(id), navigator.current)

    fun assertActions(id: Long) = assertEquals(Screen.Actions(id), navigator.current)

    fun assertEditor(id: Long? = null) = assertEquals(Screen.Edit(id), navigator.current)

    fun assertSearch() = assertEquals(Screen.Search, navigator.current)
}
