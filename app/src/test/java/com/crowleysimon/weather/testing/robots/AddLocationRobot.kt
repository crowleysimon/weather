package com.crowleysimon.weather.testing.robots

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput

/** Layer 4 domain actions for the Add Location screen over the real `MainActivity`. */
class AddLocationRobot(private val activity: WeatherActivityRobot) {
    private val rule get() = activity.composeRule

    /** Opens Add Location from Home's empty state via OK. */
    fun openFromHome() {
        activity.await("No saved location", timeoutMillis = 15_000)
        rule.onNodeWithText("Press OK to add one").assertIsDisplayed()
        activity.await("1 $ADD_TITLE", timeoutMillis = 15_000)
        activity.press(KeyEvent.KEYCODE_DPAD_CENTER)
        activity.await(ADD_TITLE, timeoutMillis = 15_000)
    }

    /**
     * Opens Add Location from Locations: `*`, [savedRows] Downs, then OK.
     * [firstRow] confirms Locations finished loading before any navigation key is sent.
     */
    fun openFromLocations(firstRow: String, savedRows: Int) {
        activity.await("1 Today", timeoutMillis = 15_000)
        activity.press(KeyEvent.KEYCODE_STAR)
        activity.await("1 Locations", timeoutMillis = 15_000)
        activity.press(KeyEvent.KEYCODE_1)
        activity.await(firstRow, timeoutMillis = 15_000)
        repeat(savedRows) { activity.press(KeyEvent.KEYCODE_DPAD_DOWN) }
        activity.press(KeyEvent.KEYCODE_DPAD_CENTER)
        activity.await("Search for an Australian place", timeoutMillis = 15_000)
    }

    /** IME text entry; action keys still travel through the real activity. */
    fun type(query: String) {
        rule.onNode(hasSetTextAction()).performTextInput(query)
    }

    fun clearSearchField() {
        rule.onNode(hasSetTextAction()).performTextClearance()
    }

    /** Waits for an input node to exist, without requiring focus. */
    fun awaitSearchFieldInput(timeoutMillis: Long = 15_000) {
        activity.waitUntil(timeoutMillis = timeoutMillis) {
            rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
        }
    }

    fun awaitSearchFieldFocus(timeoutMillis: Long = 10_000) {
        activity.waitUntil(timeoutMillis = timeoutMillis) { searchFieldHasFocus() }
    }

    fun awaitSearchFieldFocusLoss(timeoutMillis: Long = 5_000) {
        activity.waitUntil(timeoutMillis = timeoutMillis) { !searchFieldHasFocus() }
    }

    fun searchFieldHasFocus(): Boolean = runCatching {
        rule.onNode(hasSetTextAction()).assertIsFocused()
    }.isSuccess

    fun assertSearchFieldText(text: String) {
        rule.onNode(hasSetTextAction()).assertTextEquals(text)
    }

    /**
     * Polls a persisted-state condition, idling between reads so writes queued
     * on the main looper can land instead of starving inside `runBlocking`.
     */
    fun awaitPersisted(what: String, timeoutMillis: Long = 15_000, read: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMillis
        while (SystemClock.uptimeMillis() < deadline) {
            if (read()) return
            activity.waitForIdle()
        }
        throw AssertionError("timed out waiting for $what")
    }

    /** A capped result has no `Selected` semantics node in the unmerged tree. */
    fun assertResultNotSelected(text: String) {
        rule.onNode(
            isSelected() and hasAnyDescendant(hasText(text)),
            useUnmergedTree = true,
        ).assertDoesNotExist()
    }

    private companion object {
        const val ADD_TITLE = "Add location"
    }
}
