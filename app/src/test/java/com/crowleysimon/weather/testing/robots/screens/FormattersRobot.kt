package com.crowleysimon.weather.testing.robots.screens

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import com.crowleysimon.weather.ui.format.Formatters
import com.crowleysimon.weather.ui.theme.WeatherTheme

class FormattersRobot(harness: ScreenTestHarness) : WeatherScreenRobot(harness) {
    fun showTemperatureWithMissing(value: Double) {
        showText { Formatters.temperature(value) + "|" + Formatters.temperature(null) }
    }

    fun showTemperature(value: Double) {
        showText { Formatters.temperature(value) }
    }

    fun showTemperatureRangeVariants(min: Double, max: Double) {
        showText {
            val hottest = Formatters.tempRange(min, max)
            val noMin = Formatters.tempRange(null, max)
            val noMax = Formatters.tempRange(max, null)
            val noEither = Formatters.tempRange(null, null)
            "$hottest|$noMin|$noMax|$noEither"
        }
    }

    fun showWindSpeedWithMissing(value: Double) {
        showText { Formatters.windSpeed(value) + "|" + Formatters.windSpeed(null) }
    }

    fun showMillimetresVariants(small: Double, whole: Double) {
        showText {
            val smallText = Formatters.millimetres(small)
            val wholeText = Formatters.millimetres(whole)
            val none = Formatters.millimetres(null)
            "$smallText|$wholeText|$none"
        }
    }

    fun assertRenderedText(expected: String) {
        driver.assertTextExists(expected)
    }

    private fun showText(text: @Composable () -> String) {
        driver.setContent {
            WeatherTheme { Text(text()) }
        }
    }
}
