package com.crowleysimon.weather.testing.robots.settings

import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import java.io.File

/** Drives Settings' real TileFetcher row and observes the production disk cache. */
class TileCacheRobot(
    private val host: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(host.composeRule)) {
    fun await(text: String) {
        waitUntil(timeoutMillis = 15_000) { driver.textExists(text) }
    }

    fun press(keyCode: Int) {
        host.dispatchKey(keyCode)
        host.waitForIdle()
    }

    fun openClearCacheRow() {
        press(android.view.KeyEvent.KEYCODE_5)
        await("1 Refresh interval: 1 hour")
        repeat(3) { press(android.view.KeyEvent.KEYCODE_DPAD_DOWN) }
        await("4 Clear tile cache")
        driver.assertTextDisplayed("4 Clear tile cache")
    }

    fun clearCache() = press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)

    /** Keep the original asynchronous filesystem polling and idle pumping. */
    fun waitUntilCacheEmpty(cacheDir: File) {
        val deadline = System.nanoTime() + 15_000_000_000L
        while (System.nanoTime() < deadline && cacheDir.listFiles()?.isNotEmpty() == true) {
            host.waitForIdle()
            Thread.sleep(10)
        }
    }
}
