package com.crowleysimon.weather.testing.robots.keyflow

import android.view.KeyEvent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot

/** Real-activity key navigation, with each original dispatch timing made explicit. */
class KeyFlowRobot(private val activity: WeatherActivityRobot) {
    private val compose = ComposeRobot(activity.composeRule)

    /** The observable root-Back consequence; consumption itself is not asserted. */
    val isFinishing: Boolean get() = activity.activity.isFinishing

    fun waitForIdle() = activity.waitForIdle()

    fun waitUntil(timeoutMillis: Long, predicate: () -> Boolean) =
        activity.waitUntil(timeoutMillis, predicate)

    fun await(text: String, substring: Boolean = false) {
        activity.waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    fun matches(text: String, substring: Boolean = false) = compose.textExists(text, substring)

    /**
     * One real activity key press, then let the composition settle.
     *
     * DpadList's preview handler closes over selectedIndex as of the current
     * composition. A real handset draws a frame between two key presses, so this
     * test does as well; otherwise Down then OK could use a stale highlight.
     */
    fun press(keyCode: Int) {
        activity.dispatchKey(keyCode)
        activity.waitForIdle()
    }

    /** A press that is itself an auto-repeat, with no initial press before it. */
    fun pressRepeat(keyCode: Int) {
        activity.dispatchKey(keyCode, repeatCount = 3)
        activity.waitForIdle()
    }

    /**
     * Dispatch on the UI thread and return the raw consumed result unchanged.
     * The test separately asserts both consumption and the intended key effect.
     */
    fun keyConsumed(keyCode: Int, repeatCount: Int = 0): Boolean {
        var consumed = false
        compose.withCompose {
            runOnUiThread {
                consumed = activity.dispatchKey(keyCode, repeatCount)
            }
        }
        activity.waitForIdle()
        return consumed
    }

    /** Action holds use the original tight raw DOWN/repeat/UP sequence, with no idle. */
    fun holdActionKey(keyCode: Int) {
        activity.holdKey(keyCode)
    }

    /**
     * Direction movement needs a composition frame after every key event so the
     * next event reads the previous event's selected row. This deliberately keeps
     * the original repeated DOWN/UP presses rather than substituting an action hold.
     */
    fun holdDirection(keyCode: Int, presses: Int = 4) {
        repeat(presses) { press(keyCode) }
    }

    fun back() = activity.back()

    fun awaitHome() = await(HOME_FIRST_ROW)

    fun assertOnHome() = assertTextDisplayed(HOME_FIRST_ROW)

    fun openSettings() {
        awaitHome()
        press(KeyEvent.KEYCODE_5)
        await(SETTINGS_FIRST_ROW)
    }

    /** Walks the Settings list down to the row [rows] below the first, and waits. */
    fun focusSettingsRow(rows: Int) {
        openSettings()
        repeat(rows) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
    }

    /** Reads FocusableRow's Selected semantics in the unmerged tree. */
    fun assertRowSelected(text: String) {
        compose.withCompose {
            onNode(
                isSelected() and hasAnyDescendant(hasText(text, substring = true)),
                useUnmergedTree = true,
            ).assertIsSelected()
        }
    }

    fun assertTextDisplayed(text: String) = compose.assertTextDisplayed(text)

    /** Each hint label gets its own original zero-match semantics assertion. */
    fun assertTextNotFocused(text: String) {
        compose.withCompose {
            onAllNodes(hasText(text) and isFocused()).assertCountEquals(0)
        }
    }

    fun awaitSearchFieldFocus() {
        activity.waitUntil(timeoutMillis = 10_000) { searchFieldHasFocus() }
    }

    /** The Add Location field's own semantics, so focus is read rather than inferred. */
    fun searchFieldHasFocus(): Boolean = runCatching {
        compose.withCompose { onNode(hasSetTextAction()).assertIsFocused() }
    }.isSuccess

    private companion object {
        const val HOME_FIRST_ROW = "1 Today"
        const val SETTINGS_FIRST_ROW = "1 Refresh interval: 1 hour"
    }
}
