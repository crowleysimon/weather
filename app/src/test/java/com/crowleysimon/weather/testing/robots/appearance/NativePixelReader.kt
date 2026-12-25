package com.crowleysimon.weather.testing.robots.appearance

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.crowleysimon.weather.testing.robots.ComposeRobot

/** Native-window capture primitives; no expected visual behavior is changed here. */
internal object NativePixelReader {
    fun captureRoot(driver: ComposeRobot): PixelMap = driver.withCompose {
        onRoot().captureToImage().toPixelMap()
    }

    fun captureText(driver: ComposeRobot, text: String): PixelMap = driver.withCompose {
        onNodeWithText(text).captureToImage().toPixelMap()
    }

    /** The original step-four opaque-pixel scan, including its terminal bounds. */
    fun hasOpaquePixel(pixels: PixelMap): Boolean {
        for (x in 0 until pixels.width step 4) {
            for (y in 0 until pixels.height step 4) {
                if (pixels[x, y].alpha == 1f) return true
            }
        }
        return false
    }

    /** A uniform non-fill horizontal stroke in the row's first twelve pixel rows. */
    fun findBorderLine(pixels: PixelMap, fill: Color): Color? {
        for (y in 0 until minOf(12, pixels.height)) {
            val colours = ((pixels.width / 4) until (pixels.width * 3 / 4)).map { x -> pixels[x, y] }
            val first = colours.first()
            if (first != fill && colours.all { it == first }) return first
        }
        return null
    }
}
