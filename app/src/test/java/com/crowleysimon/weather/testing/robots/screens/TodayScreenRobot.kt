package com.crowleysimon.weather.testing.robots.screens

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import com.crowleysimon.weather.ui.components.WEATHER_ICON_TAG
import com.crowleysimon.weather.ui.screens.today.TodayScreen
import com.crowleysimon.weather.ui.screens.today.TodayViewModel
import com.crowleysimon.weather.ui.theme.WeatherTheme

class TodayScreenRobot(harness: ScreenTestHarness) : WeatherScreenRobot(harness) {
    fun show(viewModel: TodayViewModel) {
        driver.setContent {
            WeatherTheme {
                ScreenHost {
                    TodayScreen(onClose = { }, viewModel = viewModel)
                }
            }
        }
    }

    fun awaitText(text: String) {
        withCompose {
            waitUntil(timeoutMillis = 5_000) {
                onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText(text, substring = true).assertExists()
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

    fun moveSelectionDown() {
        driver.pressRoot(Key.DirectionDown)
        waitForIdle()
    }

    fun assertSelectedHour(label: String) {
        withCompose {
            onNode(
                isSelected() and hasAnyDescendant(hasText(label, substring = true)),
                useUnmergedTree = true,
            ).assertIsSelected()
        }
    }

    fun awaitHourToDisappear(label: String) {
        withCompose {
            waitUntil(timeoutMillis = 5_000) {
                onAllNodes(hasText(label, substring = true)).fetchSemanticsNodes().isEmpty()
            }
            waitForIdle()
        }
    }
}
