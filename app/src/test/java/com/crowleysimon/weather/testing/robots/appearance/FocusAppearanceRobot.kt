package com.crowleysimon.weather.testing.robots.appearance

import android.view.KeyEvent
import androidx.compose.ui.graphics.Color
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot

/** One native row capture, with both original pixel observations derived from it. */
data class FocusRowAppearance(
    val hasOpaquePixel: Boolean,
    val borderColour: Color?,
)

/** Native-pixel focus inspection on the real activity, without inferred focus assertions. */
class FocusAppearanceRobot(
    private val activity: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(activity.composeRule)) {
    fun await(text: String) {
        waitUntil(timeoutMillis = 10_000) { driver.textExists(text) }
    }

    fun rootHasOpaquePixel(): Boolean = NativePixelReader.hasOpaquePixel(
        NativePixelReader.captureRoot(driver),
    )

    fun captureRow(text: String): FocusRowAppearance {
        val pixels = NativePixelReader.captureText(driver, text)
        val fill = pixels[pixels.width / 2, pixels.height / 2]
        return FocusRowAppearance(
            hasOpaquePixel = NativePixelReader.hasOpaquePixel(pixels),
            borderColour = NativePixelReader.findBorderLine(pixels, fill),
        )
    }

    /** Raw DPAD_DOWN followed by the original composition idle. */
    fun moveFocusDown() {
        activity.dispatchKey(KeyEvent.KEYCODE_DPAD_DOWN)
        waitForIdle()
    }
}
