package com.crowleysimon.weather.testing.robots.screens

import androidx.compose.ui.input.key.Key
import com.crowleysimon.weather.testing.ScreenHost
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import com.crowleysimon.weather.ui.screens.about.AboutScreen
import com.crowleysimon.weather.ui.theme.WeatherTheme

class AboutScreenRobot(harness: ScreenTestHarness) : WeatherScreenRobot(harness) {
    fun show(onClose: () -> Unit = {}) {
        driver.setContent {
            WeatherTheme {
                ScreenHost { AboutScreen(onClose = onClose) }
            }
        }
        waitForIdle()
    }

    fun assertParagraphsDisplayed(paragraphs: List<String>) {
        paragraphs.forEach { driver.assertTextDisplayed(it) }
    }

    fun pressOk() {
        driver.pressRoot(Key.Enter)
        waitForIdle()
    }

    fun assertHintBarHidden() {
        withCompose { this@withCompose.assertHintBarHidden() }
    }
}
