package com.crowleysimon.weather.testing.robots.settings

import androidx.core.view.WindowCompat
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot

/** Drives Settings rows and observes their activity- and window-level consequences. */
class SettingsRobot(
    private val host: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(host.composeRule)) {
    val homeFirstRow = "1 Today"
    val intervalRow = "1 Refresh interval: 1 hour"
    val hintBarRow = "2 Hint bar: Default"
    val themeRow = "3 Theme: System"
    val clearCacheRow = "4 Clear tile cache"

    /** The hint bar renders key and label separately, so the label is the probe. */
    val changeHint = "Change"

    fun await(text: String, substring: Boolean = false) {
        waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    fun matches(text: String, substring: Boolean = false): Boolean =
        driver.textExists(text, substring)

    fun press(keyCode: Int) {
        host.dispatchKey(keyCode)
        host.waitForIdle()
    }

    fun back() = host.back()

    fun down(rows: Int) = repeat(rows) { press(android.view.KeyEvent.KEYCODE_DPAD_DOWN) }

    /** Home's fifth numbered row, matched independently of its persisted interval. */
    fun openSettings() {
        press(android.view.KeyEvent.KEYCODE_5)
        await("Refresh interval:", substring = true)
    }

    /** Advertise Change only on adjustable rows; Close and Open are never Settings hints. */
    fun assertHints(change: Boolean) {
        driver.assertTextNotExists("Close")
        driver.assertTextNotExists("Open")
        if (change) {
            driver.assertTextDisplayed("◀▶")
            driver.assertTextDisplayed("Change")
        } else {
            withCompose { this.assertHintBarHidden() }
            driver.assertTextNotExists("Change")
        }
    }

    fun assertDisplayed(text: String, substring: Boolean = false) =
        driver.assertTextDisplayed(text, substring)

    fun lightStatusIcons(): Boolean {
        val activity = host.activity
        return WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            .isAppearanceLightStatusBars
    }

    /** Preserve the real Activity.holdKey event stream and its per-event callback. */
    fun holdKey(keyCode: Int, repeats: Int = 3, between: (Int) -> Unit = {}) =
        host.holdKey(keyCode, repeats, between)

    fun recreate() = host.recreate()
}
