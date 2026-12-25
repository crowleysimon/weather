package com.crowleysimon.weather.testing.robots.screens

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import com.crowleysimon.weather.ui.components.WEATHER_ICON_TAG
import com.crowleysimon.weather.ui.screens.week.WeekScreen
import com.crowleysimon.weather.ui.screens.week.WeekViewModel
import com.crowleysimon.weather.ui.theme.WeatherTheme

class WeekScreenRobot(harness: ScreenTestHarness) : WeatherScreenRobot(harness) {
    fun show(viewModel: WeekViewModel) {
        driver.setContent {
            WeatherTheme {
                ScreenHost {
                    WeekScreen(onClose = { }, viewModel = viewModel)
                }
            }
        }
    }

    fun awaitText(text: String) {
        withCompose {
            waitUntil(timeoutMillis = 5_000) {
                onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
            onAllNodes(hasText(text, substring = true))[0].assertExists()
        }
    }

    fun assertWeatherIconCount(expected: Int) {
        withCompose {
            onAllNodesWithTag(WEATHER_ICON_TAG, useUnmergedTree = true).assertCountEquals(expected)
        }
    }

    fun assertHintBarHidden() {
        withCompose { this@withCompose.assertHintBarHidden() }
    }
}
