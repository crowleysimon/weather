package com.crowleysimon.weather.testing.robots.forecast

import android.view.KeyEvent
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import java.time.Duration
import org.robolectric.Shadows.shadowOf

/** Home's real refresh key, status text, and age ticker. */
class HomeForecastRobot(
    private val activity: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(activity.composeRule)) {
    /** Refresh through MainActivity's real CALL dispatch path. */
    fun pressCall() {
        activity.dispatchKey(KeyEvent.KEYCODE_CALL)
        waitForIdle()
    }

    /** Network-backed Home reads retain the original fifteen-second bound. */
    fun awaitText(text: String, substring: Boolean = false) {
        waitUntil(timeoutMillis = 15_000) { textExists(text, substring) }
    }

    fun textExists(text: String, substring: Boolean = false): Boolean =
        driver.textExists(text, substring)

    fun assertTextDisplayed(text: String, substring: Boolean = false) =
        driver.assertTextDisplayed(text, substring)

    fun awaitUpdatingStatusCleared() {
        waitUntil(timeoutMillis = 5_000) { !textExists("Updating…", substring = true) }
    }

    /** Cross Home's own thirty-second age ticker without touching the wall clock. */
    fun advanceAgeTickerPastOneInterval() {
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(31))
        waitForIdle()
    }
}
