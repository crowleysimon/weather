package com.crowleysimon.weather

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.crowleysimon.weather.data.ActiveWeatherSource
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.family.ui.components.LocalFamilyHintBarStyle
import com.crowleysimon.weather.settings.HintBarStyle
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.settings.ThemeChoice
import com.crowleysimon.weather.settings.toFamily
import com.crowleysimon.weather.ui.WeatherRoot
import com.crowleysimon.weather.ui.nav.AppController
import com.crowleysimon.weather.ui.nav.HardwareKey
import com.crowleysimon.weather.ui.nav.Navigator
import com.crowleysimon.weather.ui.theme.WeatherTheme
import com.crowleysimon.weather.work.RefreshState
import com.crowleysimon.weather.work.RefreshScheduler
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Hardware-key contract (family §1, weather deviations in the spec):
 * - Call: global refresh — always consumed so the dialer never opens.
 * - `#`: cycle the active saved location.
 * - `*`: screen-contextual, routed by [AppController].
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val navigator = Navigator()
    private lateinit var controller: AppController

    @Inject
    lateinit var refreshState: RefreshState

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var scheduler: RefreshScheduler

    @Inject
    lateinit var activeWeather: ActiveWeatherSource

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        navigator.restoreState(savedInstanceState)
        controller = AppController(
            navigator = navigator,
            cycleActiveLocation = { cycleActiveLocation() },
        )
        lifecycleScope.launch {
            settings.refreshIntervalHours
                .distinctUntilChanged()
                .collect { hours -> scheduler.schedule(hours) }
        }
        enableEdgeToEdge()
        setContent {
            val hintBarStyle by settings.hintBarStyle
                .collectAsStateWithLifecycle(initialValue = HintBarStyle.DEFAULT)
            val themeChoice by settings.themeChoice
                .collectAsStateWithLifecycle(initialValue = ThemeChoice.SYSTEM)
            val family by activeWeather.family
                .collectAsStateWithLifecycle(initialValue = null)
            val darkTheme = themeChoice.isDark(isSystemInDarkTheme())
            // enableEdgeToEdge() defaults to the *device* uiMode, but the bars sit on
            // the *app's* surface: with a theme choice that disagrees with the device,
            // white icons on the light scheme become invisible.
            val view = LocalView.current
            SideEffect {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
            CompositionLocalProvider(LocalFamilyHintBarStyle provides hintBarStyle.toFamily()) {
                WeatherTheme(
                    darkTheme = darkTheme,
                    family = family,
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        WeatherRoot(navigator = navigator, controller = controller)
                    }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_CALL) {
            if (event.repeatCount == 0) {
                lifecycleScope.launch { refreshState.refreshNow() }
            }
            return true // consumed always: the dialer must never open
        }
        if (event.repeatCount == 0) {
            when (keyCode) {
                KeyEvent.KEYCODE_STAR -> {
                    controller.handleKey(HardwareKey.Star)
                    return true
                }

                KeyEvent.KEYCODE_POUND -> {
                    // Routing decides where cycling applies (Radar is excluded);
                    // the key is consumed either way.
                    controller.handleKey(HardwareKey.Pound)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        navigator.saveState(outState)
    }

    private fun cycleActiveLocation(): Boolean {
        lifecycleScope.launch {
            val all = locations.allActive()
            if (all.isNotEmpty()) {
                val activeId = settings.activeLocationId.first()
                val index = all.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
                settings.setActiveLocationId(all[(index + 1) % all.size].id)
            }
        }
        return true
    }
}
