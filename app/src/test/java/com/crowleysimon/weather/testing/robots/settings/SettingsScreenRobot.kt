package com.crowleysimon.weather.testing.robots.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.ui.screens.settings.SettingsScreen
import com.crowleysimon.weather.ui.screens.settings.SettingsViewModel
import com.crowleysimon.weather.ui.theme.WeatherTheme

class SettingsScreenRobot(
    harness: ScreenTestHarness,
) : WeatherScreenRobot(harness) {
    fun show(viewModel: SettingsViewModel) {
        driver.setContent {
            WeatherTheme {
                SettingsScreen(
                    onClose = {},
                    onAbout = {},
                    onLicences = {},
                    viewModel = viewModel,
                )
            }
        }
    }

    fun assertDefaultRows() {
        assertEventually(
            "1 Refresh interval: 1 hour",
            "2 Hint bar: Default",
            "3 Theme: System",
            "4 Clear tile cache",
            "5 About",
            "6 Open-source licences",
        )
        withCompose {
            onNodeWithText("◀▶").assertExists()
            onNodeWithText("Change").assertExists()
            onNodeWithText("Close").assertDoesNotExist()
        }
    }

    fun cycleValueForward() = driver.pressRoot(Key.DirectionRight)

    fun cycleValueBackward() = driver.pressRoot(Key.DirectionLeft)

    fun moveToNextRow() = driver.pressRoot(Key.DirectionDown)

    fun moveToNextRowAndSettle() {
        moveToNextRow()
        waitForIdle()
    }

    fun focusThemeRow() {
        repeat(2) { moveToNextRow() }
    }

    fun focusClearCacheRow() {
        repeat(3) { moveToNextRow() }
    }

    fun selectFocusedRow() = driver.pressRoot(Key.DirectionCenter)

    fun assertRefreshInterval(hours: Int) {
        val unit = if (hours == 1) "hour" else "hours"
        assertEventually("1 Refresh interval: $hours $unit")
    }

    fun assertTheme(label: String) = assertEventually("3 Theme: $label")

    fun assertValueHints() = assertHints(change = true)

    fun assertActionHints() = assertHints(change = false)

    private fun assertEventually(vararg texts: String) {
        texts.forEach { text ->
            waitUntil(timeoutMillis = TIMEOUT_MILLIS) {
                withCompose {
                    onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
                }
            }
            withCompose { onNodeWithText(text, substring = true).assertExists() }
        }
    }

    private fun assertHints(change: Boolean) {
        withCompose {
            onNodeWithText("Close").assertDoesNotExist()
            onNodeWithText("Open").assertDoesNotExist()
            if (change) {
                onNodeWithText("◀▶").assertIsDisplayed()
                onNodeWithText("Change").assertIsDisplayed()
            } else {
                this.assertHintBarHidden()
                onNodeWithText("Change").assertDoesNotExist()
            }
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 5_000L
    }
}
