package com.crowleysimon.weather.ui.nav

import android.os.Bundle
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList

class Navigator {
    private val stack: SnapshotStateList<Screen> = mutableStateListOf(Screen.Home)

    val current: Screen get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1

    fun push(screen: Screen) {
        stack.add(screen)
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    fun replaceTop(screen: Screen) {
        stack[stack.lastIndex] = screen
    }

    fun popToRoot() {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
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
        if (entries.isEmpty()) return
        val screens = entries.map { it.toScreen() ?: return }
        if (screens.first() != Screen.Home) return
        stack.clear()
        stack.addAll(screens)
    }

    private fun screenBundle(screen: Screen): Bundle = Bundle().apply {
        when (screen) {
            Screen.Home -> putString(KEY_TYPE, TYPE_HOME)
            Screen.HomeMore -> putString(KEY_TYPE, TYPE_HOME_MORE)
            Screen.Today -> putString(KEY_TYPE, TYPE_TODAY)
            Screen.Week -> putString(KEY_TYPE, TYPE_WEEK)
            Screen.Radar -> putString(KEY_TYPE, TYPE_RADAR)
            Screen.Locations -> putString(KEY_TYPE, TYPE_LOCATIONS)
            is Screen.LocationsMore -> {
                putString(KEY_TYPE, TYPE_LOCATIONS_MORE)
                putString(KEY_ID, screen.locationId)
            }
            Screen.AddLocation -> putString(KEY_TYPE, TYPE_ADD_LOCATION)
            Screen.Settings -> putString(KEY_TYPE, TYPE_SETTINGS)
            Screen.About -> putString(KEY_TYPE, TYPE_ABOUT)
            Screen.Licences -> putString(KEY_TYPE, TYPE_LICENCES)
            is Screen.LicenceText -> {
                putString(KEY_TYPE, TYPE_LICENCE_TEXT)
                putString(KEY_ID, screen.licenceId)
            }
        }
    }

    private fun Bundle.toScreen(): Screen? = when (getString(KEY_TYPE)) {
        TYPE_HOME -> Screen.Home
        TYPE_HOME_MORE -> Screen.HomeMore
        TYPE_TODAY -> Screen.Today
        TYPE_WEEK -> Screen.Week
        TYPE_RADAR -> Screen.Radar
        TYPE_LOCATIONS -> Screen.Locations
        TYPE_LOCATIONS_MORE -> getString(KEY_ID)?.let(Screen::LocationsMore)
        TYPE_ADD_LOCATION -> Screen.AddLocation
        TYPE_SETTINGS -> Screen.Settings
        TYPE_ABOUT -> Screen.About
        TYPE_LICENCES -> Screen.Licences
        TYPE_LICENCE_TEXT -> getString(KEY_ID)?.let(Screen::LicenceText)
        else -> null
    }

    private companion object {
        const val KEY_ENTRIES = "weather.nav.entries"
        const val KEY_TYPE = "type"
        const val KEY_ID = "id"
        const val TYPE_HOME = "home"
        const val TYPE_HOME_MORE = "home_more"
        const val TYPE_TODAY = "today"
        const val TYPE_WEEK = "week"
        const val TYPE_RADAR = "radar"
        const val TYPE_LOCATIONS = "locations"
        const val TYPE_LOCATIONS_MORE = "locations_more"
        const val TYPE_ADD_LOCATION = "add_location"
        const val TYPE_SETTINGS = "settings"
        const val TYPE_ABOUT = "about"
        const val TYPE_LICENCES = "licences"
        const val TYPE_LICENCE_TEXT = "licence_text"
    }
}
