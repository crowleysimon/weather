package com.crowleysimon.weather.testing.robots.host

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot

/** Real-activity interactions for the canonical seeded Home flow. */
class MainActivityHostRobot(
    private val activity: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(activity.composeRule)) {
    fun awaitText(text: String, timeoutMillis: Long = 10_000) {
        waitUntil(timeoutMillis = timeoutMillis) { driver.textExists(text) }
    }

    fun assertTextDisplayed(text: String) = driver.assertTextDisplayed(text)

    /** The original activity dispatch path, with no additional idle before polling. */
    fun pressCallKey() {
        activity.dispatchKey(KeyEvent.KEYCODE_CALL)
    }

    /** The original activity dispatch path, with no additional idle before polling. */
    fun pressPoundKey() {
        activity.dispatchKey(KeyEvent.KEYCODE_POUND)
    }

    /** Compose root key input is intentional here; do not substitute activity dispatch. */
    fun pressTodayKey() = driver.pressRoot(Key.One)

    /** Compose root key input is intentional here; do not substitute activity dispatch. */
    fun pressRadarKey() = driver.pressRoot(Key.Three)

    fun back() = activity.back()
}
