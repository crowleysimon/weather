package com.crowleysimon.weather.testing.robots.readscreens

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import com.crowleysimon.weather.R
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import com.crowleysimon.weather.ui.screens.licences.LicenceTextScreen
import com.crowleysimon.weather.ui.theme.WeatherTheme

/** Drives the read-only forecast, About, and licences screens through the real activity. */
class ReadOnlyScreensRobot(
    private val host: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(host.composeRule)) {
    val activity get() = host.activity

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

    /**
     * Asserts which row has focus through FocusableRow's Selected semantics. The
     * unmerged descendant predicate keeps the match unique when text is a subtitle.
     */
    fun assertRowSelected(text: String) {
        withCompose {
            onNode(
                isSelected() and hasAnyDescendant(hasText(text, substring = true)),
                useUnmergedTree = true,
            ).assertIsSelected()
        }
    }

    fun assertDisplayed(text: String, substring: Boolean = false) =
        driver.assertTextDisplayed(text, substring)

    fun assertMissing(text: String, substring: Boolean = false) =
        driver.assertTextNotExists(text, substring)

    fun waitUntil(conditionDescription: String, timeoutMillis: Long = 10_000, predicate: () -> Boolean) {
        withCompose {
            waitUntil(
                conditionDescription = conditionDescription,
                timeoutMillis = timeoutMillis,
            ) { predicate() }
        }
    }

    /** The version line About builds from the real package manager. */
    fun aboutVersionText(): String {
        val versionName = runCatching {
            activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
        }.getOrNull() ?: "?"
        return activity.getString(R.string.about_version, versionName)
    }

    fun openAbout() {
        press(android.view.KeyEvent.KEYCODE_5)
        await("Refresh interval:", substring = true)
        down(4)
        press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        await("This app requests no phone permissions.")
    }

    fun openLicences() {
        press(android.view.KeyEvent.KEYCODE_5)
        await("Refresh interval:", substring = true)
        down(5)
        press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        await("MIT License")
    }

    fun openMitText() {
        openLicences()
        // Row 2 is the MIT licence; OK opens its body as its own screen.
        press(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
        press(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        await("Permission is hereby granted, free of charge", substring = true)
    }

    /** Host the real defensive licence-body destination inside the running activity. */
    fun showUnknownLicence(licenceId: String) {
        host.onActivity { activity ->
            activity.setContent {
                WeatherTheme {
                    LicenceTextScreen(licenceId = licenceId, onClose = {})
                }
            }
        }
        host.waitForIdle()
    }
}
