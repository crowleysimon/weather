package com.crowleysimon.weather.ui.nav

sealed interface Screen {
    data object Home : Screen
    data object HomeMore : Screen
    data object Today : Screen
    data object Week : Screen
    data object Radar : Screen
    data object Locations : Screen
    data class LocationsMore(val locationId: String) : Screen
    data object AddLocation : Screen
    data object Settings : Screen
    data object About : Screen
    data object Licences : Screen
    data class LicenceText(val licenceId: String) : Screen
}

/**
 * Stable key for per-entry saveable state (focus/selection memory). Two visits to
 * the same screen instance (same type and arguments) share state.
 */
fun Screen.saveKey(): String = when (this) {
    Screen.Home -> "home"
    Screen.HomeMore -> "home-more"
    Screen.Today -> "today"
    Screen.Week -> "week"
    Screen.Radar -> "radar"
    Screen.Locations -> "locations"
    is Screen.LocationsMore -> "locations-more:$locationId"
    Screen.AddLocation -> "add-location"
    Screen.Settings -> "settings"
    Screen.About -> "about"
    Screen.Licences -> "licences"
    is Screen.LicenceText -> "licence-text:$licenceId"
}
