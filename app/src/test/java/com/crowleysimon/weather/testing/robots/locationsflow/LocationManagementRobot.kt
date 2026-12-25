package com.crowleysimon.weather.testing.robots.locationsflow

import android.view.KeyEvent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Saved-location navigation and semantics over the real activity and Hilt graph. */
class LocationManagementRobot(
    private val activity: WeatherActivityRobot,
    private val settings: SettingsStore,
) {
    fun await(text: String, substring: Boolean = false) {
        activity.waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    fun matches(text: String, substring: Boolean = false): Boolean = activity.withCompose {
        onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
    }

    /** One real key press through the activity, then let the composition settle. */
    private fun press(keyCode: Int) {
        activity.dispatchKey(keyCode)
        activity.waitForIdle()
    }

    fun pressStar() = press(KeyEvent.KEYCODE_STAR)

    fun pressDown() = press(KeyEvent.KEYCODE_DPAD_DOWN)

    fun pressUp() = press(KeyEvent.KEYCODE_DPAD_UP)

    fun pressCenter() = press(KeyEvent.KEYCODE_DPAD_CENTER)

    fun pressPound() = press(KeyEvent.KEYCODE_POUND)

    fun pressDigit2() = press(KeyEvent.KEYCODE_2)

    fun pressDigit9() = press(KeyEvent.KEYCODE_9)

    fun repeatDigit2() {
        activity.dispatchKey(KeyEvent.KEYCODE_2, repeatCount = 3)
        activity.waitForIdle()
    }

    fun holdStar() = activity.holdKey(KeyEvent.KEYCODE_STAR)

    fun holdCenter() = activity.holdKey(KeyEvent.KEYCODE_DPAD_CENTER)

    fun back() = activity.back()

    fun openLocations() {
        pressStar()
        // Matched on a prefix: which row carries the "Active" marker depends on what
        // the test has already selected, and the first row is there either way.
        await("1 Wollongong, New South Wales", substring = true)
    }

    /** The `*`-routed "more" screen for the row currently highlighted. */
    fun openMore() {
        pressStar()
        await("1 Set as active")
    }

    /** The list with the highlight on Canberra. */
    fun highlightCanberra() {
        openLocations()
        pressDown()
        assertTextDisplayed("2 Canberra, Australian Capital Territory")
    }

    fun activeId(): String? = runBlocking { settings.activeLocationId.first() }

    /**
     * Waits for the stored selection to become [id]. Deleting the active location
     * clears the store only after the row is already gone — `delete()` commits the
     * Room delete first and only then reads and rewrites the DataStore — so
     * asserting straight after the list update races the clear.
     *
     * Each poll attempt performs a node query first: the clear is a DataStore write
     * queued on the delete coroutine, so it needs the main looper to move, and
     * `waitUntil`'s own polling does not move it here — a node query does
     * (`getRoots` -> `waitForIdle`). A loop that only read the store never let the
     * write land (rss 961613a / family note, 2026-09-30).
     */
    fun awaitActiveId(id: String?) {
        activity.waitUntil(timeoutMillis = 10_000) {
            activity.withCompose { onRoot().assertExists() }
            activeId() == id
        }
    }

    /** The delete confirmation, opened with keys from the more screen. */
    fun openDeleteDialog() {
        pressDown()
        await("2 Delete")
        pressCenter()
        await("Delete location?")
    }

    fun assertTextDisplayed(text: String, substring: Boolean = false) {
        activity.withCompose {
            onNodeWithText(text, substring = substring).assertIsDisplayed()
        }
    }

    fun assertTextCount(text: String, count: Int) {
        activity.withCompose { onAllNodesWithText(text).assertCountEquals(count) }
    }

    fun textCount(text: String): Int = activity.withCompose {
        onAllNodesWithText(text).fetchSemanticsNodes().size
    }

    fun clickText(text: String) {
        activity.withCompose { onNodeWithText(text).performClick() }
    }

    /**
     * Asserts *which* row the list has selected, through the `Selected` semantics
     * `FocusableRow` publishes for `index == selectedIndex && hasFocus`.
     */
    fun assertRowSelected(text: String) {
        activity.withCompose {
            onNode(
                isSelected() and hasAnyDescendant(hasText(text, substring = true)),
                useUnmergedTree = true,
            ).assertIsSelected()
        }
    }
}
