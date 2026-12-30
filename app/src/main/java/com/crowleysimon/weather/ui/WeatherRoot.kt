package com.crowleysimon.weather.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import com.crowleysimon.weather.ui.nav.AppController
import com.crowleysimon.weather.ui.nav.Navigator
import com.crowleysimon.weather.ui.nav.Screen
import com.crowleysimon.weather.ui.nav.saveKey
import com.crowleysimon.weather.ui.screens.addlocation.AddLocationScreen
import com.crowleysimon.weather.ui.screens.about.AboutScreen
import com.crowleysimon.weather.ui.screens.home.HomeMoreScreen
import com.crowleysimon.weather.ui.screens.home.HomeScreen
import com.crowleysimon.weather.ui.screens.licences.LicenceTextScreen
import com.crowleysimon.weather.ui.screens.licences.LicencesScreen
import com.crowleysimon.weather.ui.screens.locations.LocationsMoreScreen
import com.crowleysimon.weather.ui.screens.locations.LocationsScreen
import com.crowleysimon.weather.ui.screens.radar.RadarScreen
import com.crowleysimon.weather.ui.screens.settings.SettingsScreen
import com.crowleysimon.weather.ui.screens.today.TodayScreen
import com.crowleysimon.weather.ui.screens.week.WeekScreen

@Composable
fun WeatherRoot(navigator: Navigator, controller: AppController) {
    BackHandler(enabled = navigator.canGoBack) { navigator.pop() }

    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val stateHolder = rememberSaveableStateHolder()
    // Edge-to-edge is enabled in MainActivity; pad the content once at the root so
    // screens stay inside the status bar, side cutouts and the top of the screen.
    // The bottom (navigation bar) inset is left to the HintBar, whose background
    // owns it so its colour runs all the way down to the bottom of the screen.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                ),
            ),
    ) {
        AnimatedContent(
            targetState = navigator.current,
            transitionSpec = {
                (slideInHorizontally(animationSpec = spatial) { it / 6 } +
                    fadeIn(animationSpec = effects)).togetherWith(
                    slideOutHorizontally(animationSpec = spatial) { -it / 6 } +
                        fadeOut(animationSpec = effects),
                )
            },
            label = "screen",
        ) { screen ->
            stateHolder.SaveableStateProvider(screen.saveKey()) {
                when (screen) {
                    Screen.Home -> HomeScreen(navigator = navigator, controller = controller)

                    Screen.HomeMore -> HomeMoreScreen(navigator = navigator)

                    Screen.Today -> TodayScreen(onClose = { navigator.pop() })

                    Screen.Week -> WeekScreen(onClose = { navigator.pop() })

                    Screen.Radar -> RadarScreen(
                        onClose = { navigator.pop() },
                        onAddLocation = { navigator.push(Screen.AddLocation) },
                    )

                    Screen.Locations -> LocationsScreen(
                        navigator = navigator,
                        controller = controller,
                        onAdd = { navigator.push(Screen.AddLocation) },
                        onClose = { navigator.pop() },
                    )

                    is Screen.LocationsMore -> LocationsMoreScreen(
                        locationId = screen.locationId,
                        onClose = { navigator.pop() },
                        controller = controller,
                    )

                    Screen.AddLocation -> AddLocationScreen(
                        onClose = { navigator.pop() },
                        controller = controller,
                    )

                    Screen.Settings -> SettingsScreen(
                        onClose = { navigator.pop() },
                        onAbout = { navigator.push(Screen.About) },
                        onLicences = { navigator.push(Screen.Licences) },
                    )

                    Screen.About -> AboutScreen(onClose = { navigator.pop() })

                    Screen.Licences -> LicencesScreen(
                        onOpenLicence = { navigator.push(Screen.LicenceText(it.id)) },
                        onClose = { navigator.pop() },
                    )

                    is Screen.LicenceText -> LicenceTextScreen(
                        licenceId = screen.licenceId,
                        onClose = { navigator.pop() },
                    )
                }
            }
        }
    }
}
