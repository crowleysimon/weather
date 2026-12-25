package com.crowleysimon.weather.testing.robots.host

import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot

/** Touch, activity-key, and Back paths shared by the real HintBar flows. */
class HintBarRobot(
    private val activity: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(activity.composeRule)) {
    fun await(text: String, substring: Boolean = false) {
        waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    fun matches(text: String, substring: Boolean = false) = driver.textExists(text, substring)

    fun assertTextDisplayed(text: String) = driver.assertTextDisplayed(text)

    fun clickText(text: String) = driver.clickText(text)

    /** Preserve raw Activity.dispatchKeyEvent timing; callers choose when to wait. */
    fun dispatchKey(keyCode: Int) {
        activity.dispatchKey(keyCode)
    }

    fun back() = activity.back()

    fun awaitRefreshAfter(before: Int, currentCount: () -> Int) {
        waitUntil(timeoutMillis = 5_000) { currentCount() > before }
    }

    /** Preserve condition descriptions used by the original integration waits. */
    fun awaitCondition(conditionDescription: String, predicate: () -> Boolean) {
        withCompose {
            waitUntil(
                conditionDescription = conditionDescription,
                timeoutMillis = 10_000,
                condition = predicate,
            )
        }
    }
}
