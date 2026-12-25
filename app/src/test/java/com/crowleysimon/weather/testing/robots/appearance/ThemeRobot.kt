package com.crowleysimon.weather.testing.robots.appearance

import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import org.junit.Assert.assertEquals

/** Real activity pixels and theme/window signals for weather-family appearance. */
class ThemeRobot(
    private val activity: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(activity.composeRule)) {
    fun await(text: String) {
        waitUntil(timeoutMillis = 10_000) { driver.textExists(text) }
    }

    fun lightStatusIcons(): Boolean {
        val window = activity.activity.window
        return WindowCompat.getInsetsController(window, window.decorView)
            .isAppearanceLightStatusBars
    }

    fun awaitLightStatusIcons() {
        waitUntil(timeoutMillis = 10_000) { lightStatusIcons() }
    }

    fun awaitDarkStatusIcons() {
        waitUntil(timeoutMillis = 10_000) { !lightStatusIcons() }
    }

    /** Read the real window's two top corners and retain their agreement assertion. */
    fun topWindowCorners(): Color {
        val pixels = NativePixelReader.captureRoot(driver)
        val corners = listOf(pixels[0, 0], pixels[pixels.width - 1, 0])
        assertEquals("the window's top corners must paint one surface", 1, corners.toSet().size)
        return corners.first()
    }

    /** The focused row's outermost stroke, or null while the border is not painted. */
    private fun borderColour(): Color? {
        val pixels = NativePixelReader.captureText(driver, HOME_FIRST_ROW)
        val fill = pixels[pixels.width / 2, pixels.height / 2]
        return NativePixelReader.findBorderLine(pixels, fill)
    }

    /** Waits for the animated border to settle on [expected], then captures its result. */
    fun awaitBorder(expected: Color): Color {
        withCompose {
            waitUntil(
                conditionDescription = "the focused row's border must paint $expected",
                timeoutMillis = 10_000,
            ) { borderColour() == expected }
        }
        return borderColour()!!
    }

    private companion object {
        const val HOME_FIRST_ROW = "1 Today"
    }
}
