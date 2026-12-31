package com.crowleysimon.weather.testing.robots

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.crowleysimon.weather.settings.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Layer 4 domain actions for the Locations and LocationsMore screens. */
class LocationsRobot(
    private val activity: WeatherActivityRobot,
    private val settings: SettingsStore? = null,
) {
    private val rule get() = activity.composeRule

    /** Opens Locations via `*` (HomeMore) -> digit `1` and waits for [awaitText]. */
    fun openLocations(awaitText: String? = null, substring: Boolean = false) {
        activity.press(KeyEvent.KEYCODE_STAR)
        activity.await("1 Locations")
        activity.press(KeyEvent.KEYCODE_1)
        if (awaitText != null) {
            activity.await(awaitText, substring = substring)
        } else {
            activity.await("Locations")
        }
    }

    /** Opens the `*`-routed More screen for the row currently highlighted. */
    fun openMore() {
        activity.press(KeyEvent.KEYCODE_STAR)
        activity.await("1 Set as active")
    }

    /** Opens the delete confirmation dialog with keys from the More screen. */
    fun openDeleteDialog() {
        activity.press(KeyEvent.KEYCODE_DPAD_DOWN)
        activity.await("2 Delete")
        activity.press(KeyEvent.KEYCODE_DPAD_CENTER)
        activity.await("Delete location?")
    }

    fun tapMoreHint() {
        rule.onNodeWithText("More").performClick()
    }

    fun activeId(): String? = runBlocking {
        requireNotNull(settings) { "SettingsStore is required to read activeLocationId" }
            .activeLocationId
            .first()
    }

    /**
     * Waits for the stored selection to become [id]. Deleting the active location
     * clears the store only after the row is already gone — `delete()` commits the
     * Room delete first and only then reads and rewrites the DataStore — so
     * asserting straight after the list update races the clear.
     *
     * Each poll attempt performs a node query first so the main looper moves and
     * lets the queued DataStore write land.
     */
    fun awaitActiveId(id: String?) {
        activity.waitUntil(timeoutMillis = 10_000) {
            rule.onRoot().assertExists()
            activeId() == id
        }
    }

    /** Reads `FocusableRow`'s `Selected` semantics from the unmerged tree. */
    fun assertRowSelected(text: String, substring: Boolean = true) {
        rule.onNode(
            isSelected() and hasAnyDescendant(hasText(text, substring = substring)),
            useUnmergedTree = true,
        ).assertIsSelected()
    }
}
