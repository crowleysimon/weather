package com.crowleysimon.weather.testing.robots

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.core.view.WindowCompat
import com.crowleysimon.weather.R
import com.crowleysimon.weather.testing.assertHintBarHidden

/** Single Layer 4 driver for Settings, About, Licences, and LicenceText navigation. */
class SettingsRobot(private val activity: WeatherActivityRobot) {
    private val rule get() = activity.composeRule

    /** Opens Settings from Home via `*` (HomeMore) -> digit `2`. */
    fun openSettings() {
        activity.press(KeyEvent.KEYCODE_STAR)
        activity.await("2 Settings")
        activity.press(KeyEvent.KEYCODE_2)
        activity.await("Refresh interval:", substring = true)
    }

    /** Opens About from Home through Settings row 5. */
    fun openAbout() {
        openSettings()
        repeat(4) { activity.press(KeyEvent.KEYCODE_DPAD_DOWN) }
        activity.press(KeyEvent.KEYCODE_DPAD_CENTER)
        activity.await("This app requests no phone permissions.")
    }

    /** Opens the licences list from Home through Settings row 6. */
    fun openLicences() {
        openSettings()
        repeat(5) { activity.press(KeyEvent.KEYCODE_DPAD_DOWN) }
        activity.press(KeyEvent.KEYCODE_DPAD_CENTER)
        activity.await("MIT License")
    }

    /** Opens the MIT licence full-text screen (row 2 of Licences). */
    fun openMitText() {
        openLicences()
        activity.press(KeyEvent.KEYCODE_DPAD_DOWN)
        activity.press(KeyEvent.KEYCODE_DPAD_CENTER)
        activity.await("Permission is hereby granted", substring = true)
    }

    /** Opens the Apache 2.0 licence full-text screen (row 1 of Licences). */
    fun openApacheText(expectedHeaderSubstring: String) {
        openLicences()
        activity.press(KeyEvent.KEYCODE_DPAD_CENTER)
        activity.await(expectedHeaderSubstring, substring = true)
    }

    /** Reads the version line About formats from the real package manager. */
    fun aboutVersionText(): String {
        val host = activity.activity
        val versionName = runCatching {
            host.packageManager.getPackageInfo(host.packageName, 0).versionName
        }.getOrNull() ?: "?"
        return host.getString(R.string.about_version, versionName)
    }

    /** Advertise Change only on adjustable rows; Close and Open are never Settings hints. */
    fun assertHints(change: Boolean) {
        rule.onNodeWithText("Close").assertDoesNotExist()
        rule.onNodeWithText("Open").assertDoesNotExist()
        if (change) {
            rule.onNodeWithText("◀▶").assertIsDisplayed()
            rule.onNodeWithText("Change").assertIsDisplayed()
        } else {
            rule.assertHintBarHidden()
            rule.onNodeWithText("Change").assertDoesNotExist()
        }
    }

    fun lightStatusIcons(): Boolean {
        val host = activity.activity
        return WindowCompat.getInsetsController(host.window, host.window.decorView)
            .isAppearanceLightStatusBars
    }

    /** Reads `FocusableRow`'s `Selected` semantics from the unmerged tree. */
    fun assertRowSelected(text: String, substring: Boolean = true) {
        rule.onNode(
            isSelected() and hasAnyDescendant(hasText(text, substring = substring)),
            useUnmergedTree = true,
        ).assertIsSelected()
    }

    /** Reads `FocusableRow`'s unselected semantics from the unmerged tree. */
    fun assertRowNotSelected(text: String, substring: Boolean = false) {
        rule.onNode(
            isNotSelected() and hasAnyDescendant(hasText(text, substring = substring)),
            useUnmergedTree = true,
        ).assertIsNotSelected()
    }
}
