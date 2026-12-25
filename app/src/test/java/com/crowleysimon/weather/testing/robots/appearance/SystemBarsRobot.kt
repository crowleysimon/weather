package com.crowleysimon.weather.testing.robots.appearance

import androidx.core.view.WindowCompat
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot

/** The actual WindowInsetsController flags written by the running activity. */
class SystemBarsRobot(
    private val activity: WeatherActivityRobot,
) {
    fun lightStatusIcons(): Boolean {
        val currentActivity = activity.activity
        return WindowCompat.getInsetsController(currentActivity.window, currentActivity.window.decorView)
            .isAppearanceLightStatusBars
    }

    fun lightNavigationIcons(): Boolean {
        val currentActivity = activity.activity
        return WindowCompat.getInsetsController(currentActivity.window, currentActivity.window.decorView)
            .isAppearanceLightNavigationBars
    }

    fun awaitLightStatusIcons() {
        activity.waitUntil(timeoutMillis = 5_000) { lightStatusIcons() }
    }

    fun awaitLightNavigationIcons() {
        activity.waitUntil(timeoutMillis = 5_000) { lightNavigationIcons() }
    }
}
