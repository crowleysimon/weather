package com.crowleysimon.weather.testing.robots.work

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** The real Home and Settings activity paths used by background-refresh flows. */
class RefreshScreenRobot : TestRule {
    private val activity = WeatherActivityRobot()

    override fun apply(base: Statement, description: Description): Statement =
        activity.composeRule.apply(base, description)

    fun awaitInitialForecast() = awaitText("9.7°")

    fun awaitTodayRow() = awaitText("1 Today")

    fun openRefreshIntervalSettings() {
        press(KeyEvent.KEYCODE_5)
        awaitRefreshInterval(1)
    }

    fun increaseRefreshInterval() {
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
    }

    fun awaitRefreshInterval(hours: Int) {
        val unit = if (hours == 1) "hour" else "hours"
        awaitText("1 Refresh interval: $hours $unit")
    }

    fun awaitRefreshedForecast() = awaitText("8.7°")

    fun awaitEmptyLocations() = awaitText("No saved location")

    fun hasReading(temperature: Double): Boolean = activity.withCompose {
        onAllNodesWithText(temperatureLabel(temperature)).fetchSemanticsNodes().isNotEmpty()
    }

    fun assertWollongongForecast() {
        activity.withCompose {
            onNodeWithText("Wollongong, New South Wales").assertIsDisplayed()
            onNodeWithText("8.7°").assertIsDisplayed()
            onNodeWithText("Overcast").assertIsDisplayed()
        }
    }

    fun assertTemperatureDisplayed(temperature: Double) {
        activity.withCompose {
            onNodeWithText(temperatureLabel(temperature)).assertIsDisplayed()
        }
    }

    fun waitForIdle() = activity.waitForIdle()

    private fun awaitText(text: String) {
        activity.waitUntil(timeoutMillis = 15_000) {
            activity.withCompose {
                onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    private fun press(keyCode: Int) {
        activity.dispatchKey(keyCode)
        activity.waitForIdle()
    }

    private fun temperatureLabel(temperature: Double) = "$temperature°"
}
