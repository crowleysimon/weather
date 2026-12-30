package com.crowleysimon.weather.testing.robots

import android.os.Looper
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.time.Duration
import org.robolectric.Shadows.shadowOf

/** Layer 4 domain actions for the Home screen over the real `MainActivity`. */
class HomeRobot(private val activity: WeatherActivityRobot) {
    private val rule get() = activity.composeRule

    fun awaitReady(timeoutMillis: Long = 10_000) {
        activity.await(FIRST_ROW, timeoutMillis = timeoutMillis)
    }

    fun awaitEmpty(timeoutMillis: Long = 15_000) {
        activity.await(EMPTY_STATE, timeoutMillis = timeoutMillis)
    }

    fun refresh(settle: Boolean = true) {
        activity.press(KeyEvent.KEYCODE_CALL, settle = settle)
    }

    fun cycleLocation(settle: Boolean = true) {
        activity.press(KeyEvent.KEYCODE_POUND, settle = settle)
    }

    fun openToday() {
        activity.press(KeyEvent.KEYCODE_1)
        activity.await("Today")
    }

    fun openWeek() {
        activity.press(KeyEvent.KEYCODE_2)
        activity.await("Week")
    }

    fun openRadar() {
        activity.press(KeyEvent.KEYCODE_3)
    }

    fun tapRefreshHint() {
        rule.onNodeWithText("Refresh").performClick()
    }

    fun awaitUpdatingStatusCleared() {
        activity.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("Updating…", substring = true)
                .fetchSemanticsNodes()
                .isEmpty()
        }
    }

    /** Cross Home's 30-second age ticker without touching the wall clock. */
    fun advanceAgeTickerPastOneInterval() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31))
        activity.waitForIdle()
    }

    /** Reads `FocusableRow`'s `Selected` semantics from the unmerged tree. */
    fun assertRowSelected(text: String, substring: Boolean = false) {
        rule.onNode(
            isSelected() and hasAnyDescendant(hasText(text, substring = substring)),
            useUnmergedTree = true,
        ).assertIsSelected()
    }

    private companion object {
        const val FIRST_ROW = "1 Today"
        const val EMPTY_STATE = "No saved location"
    }
}
