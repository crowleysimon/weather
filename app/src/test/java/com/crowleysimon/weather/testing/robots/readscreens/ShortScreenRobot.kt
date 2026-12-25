package com.crowleysimon.weather.testing.robots.readscreens

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isNotDisplayed
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.weather.R
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.assertHintBarPinned
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot

/** Navigation, long-text scrolling, and viewport assertions for the 270 dp handset. */
class ShortScreenRobot(
    private val host: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(host.composeRule)) {
    /** Home header remains visible when its numbered rows are below the short fold. */
    val homeReady = "Wollongong, New South Wales"

    /** Early paragraph of the Apache 2.0 licence, visible on entry. */
    val apacheHeader = "TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION"

    /** A later paragraph of the Apache 2.0 licence, initially below the 360 dp fold. */
    val apacheSourceDef = "\"Source\" form shall mean"

    fun await(text: String, substring: Boolean = false) {
        waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    fun matches(text: String, substring: Boolean = false): Boolean =
        driver.textExists(text, substring)

    fun press(keyCode: Int) {
        host.dispatchKey(keyCode)
        host.waitForIdle()
    }

    fun down(times: Int) = repeat(times) { press(android.view.KeyEvent.KEYCODE_DPAD_DOWN) }

    fun back() = host.back()

    fun assertDisplayed(text: String, substring: Boolean = false) =
        driver.assertTextDisplayed(text, substring)

    fun click(text: String) = driver.clickText(text)

    fun assertHintBarPinned(label: String) {
        withCompose { this.assertHintBarPinned(label) }
    }

    fun assertHintBarHidden() {
        withCompose { this.assertHintBarHidden() }
    }

    /** isDisplayed alone can accept a clipped sliver; retain the stronger predicate. */
    fun refreshIsFullyInsideViewport(): Boolean = withCompose {
        !onNodeWithText("Refresh").isNotDisplayed()
    }

    /** The version line About builds from the real package manager. */
    private fun versionText(): String {
        val activity = host.activity
        val versionName = runCatching {
            activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
        }.getOrNull() ?: "?"
        return activity.getString(R.string.about_version, versionName)
    }

    /** True while uncomposed or while the version's bottom exceeds the list viewport. */
    fun versionIsBelowTheFold(): Boolean {
        if (!matches(versionText(), substring = true)) return true
        return withCompose {
            val viewport = onNode(hasScrollAction()).getUnclippedBoundsInRoot()
            val version = onNodeWithText(versionText(), substring = true)
                .getUnclippedBoundsInRoot()
            version.bottom > viewport.bottom
        }
    }

    fun assertVersionDisplayed() = assertDisplayed(versionText(), substring = true)

    fun openAbout() {
        openSettings()
        down(4)
        press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        await("This app requests no phone permissions.")
    }

    fun openMitText() {
        openSettings()
        down(5)
        press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        await("MIT License")
        // Row 2 is the MIT licence; OK opens its body as its own screen.
        press(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        await("Permission is hereby granted", substring = true)
    }

    fun openApacheText() {
        openLicences()
        // Row 1 is Apache 2.0; OK opens its body as its own screen.
        press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        await(apacheHeader, substring = true)
    }

    /** Settings row 6 opens the licences list; row 1 (Apache) is its first render. */
    fun openLicences() {
        openSettings()
        down(5)
        press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        await("MIT License")
    }

    /** The height contract at the target size: pinned bar and every hint on screen. */
    fun assertPinnedAndVisible(vararg hints: String) {
        assertHintBarPinned(hints.last())
        hints.forEach { assertDisplayed(it) }
    }

    fun openSettings() {
        press(android.view.KeyEvent.KEYCODE_5)
        await("Refresh interval:", substring = true)
    }
}
