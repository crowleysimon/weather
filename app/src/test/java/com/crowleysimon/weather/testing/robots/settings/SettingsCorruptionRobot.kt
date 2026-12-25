package com.crowleysimon.weather.testing.robots.settings

import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import java.io.File

/** Opens the real DataStore-backed Settings screen after a corrupt-file launch. */
class SettingsCorruptionRobot(
    private val host: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(host.composeRule)) {
    fun await(text: String) {
        waitUntil(timeoutMillis = 15_000) { driver.textExists(text) }
    }

    fun openSettingsWithDefaults() {
        host.dispatchKey(android.view.KeyEvent.KEYCODE_5)
        host.waitForIdle()
        await("1 Refresh interval: 1 hour")
        driver.assertTextDisplayed("1 Refresh interval: 1 hour")
    }

    /** Poll without replacing the production handler's asynchronous repair with a fake. */
    fun waitForRepair(corruptFile: File, corruptBytes: ByteArray) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (System.nanoTime() < deadline && corruptFile.readBytes().contentEquals(corruptBytes)) {
            host.waitForIdle()
            Thread.sleep(10)
        }
    }
}
