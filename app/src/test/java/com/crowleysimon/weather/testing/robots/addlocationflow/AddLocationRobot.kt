package com.crowleysimon.weather.testing.robots.addlocationflow

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.crowleysimon.weather.testing.assertHintBarHidden
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot

/** Add Location screen mechanics, including its real activity key route. */
class AddLocationRobot(private val activity: WeatherActivityRobot) {
    private val compose = ComposeRobot(activity.composeRule)

    fun waitForIdle() = activity.waitForIdle()

    fun await(text: String, substring: Boolean = false) {
        compose.waitUntil(timeoutMillis = 15_000) { matches(text, substring) }
    }

    fun matches(text: String, substring: Boolean = false) = compose.textExists(text, substring)

    /** One real activity key press, followed by the original composition settle. */
    fun press(keyCode: Int) {
        activity.dispatchKey(keyCode)
        activity.waitForIdle()
    }

    /** A repeat-only real activity key press, followed by the original settle. */
    fun pressRepeat(keyCode: Int) {
        activity.dispatchKey(keyCode, repeatCount = 3)
        activity.waitForIdle()
    }

    /** Preserve this flow's held-OK frame between every raw DOWN/UP event. */
    fun holdKeyIdlingBetweenEvents(keyCode: Int) {
        activity.holdKey(keyCode) { activity.waitForIdle() }
    }

    fun back() = activity.back()

    /**
     * Polls a persisted-state condition, idling between reads.
     *
     * The write happens in the screen's ViewModel scope, so it lands on a later
     * looper turn than the key press that triggered it. A predicate that blocks the
     * main thread with `runBlocking` starves that very turn, so the poll idles
     * explicitly between attempts instead of relying on the condition to appear as a
     * side effect.
     */
    fun awaitPersisted(what: String, read: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (read()) return
            activity.waitForIdle()
        }
        throw AssertionError("timed out waiting for $what")
    }

    /**
     * Home's empty state: the first row is "Add location", and OK opens the screen.
     * Asserting the row first is what makes the key press mean something — a test
     * that pressed OK and then looked for the screen would pass even if the row had
     * never been rendered.
     */
    fun openFromHome() {
        await("No saved location")
        assertTextDisplayed("Press OK to add one")
        await("1 $ADD_TITLE")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await(ADD_TITLE)
    }

    /**
     * Reaches Add location from Locations: `*`, [savedRows] Downs, then OK.
     * [firstRow] proves that Locations rendered before any navigation key is sent.
     */
    fun openFromLocations(firstRow: String, savedRows: Int) {
        await("1 Today")
        press(KeyEvent.KEYCODE_STAR)
        await(firstRow)
        repeat(savedRows) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Search for an Australian place")
    }

    /** IME text entry; action keys still travel through the real activity. */
    fun type(query: String) {
        compose.withCompose { onNode(hasSetTextAction()).performTextInput(query) }
    }

    fun clearSearchField() {
        compose.withCompose { onNode(hasSetTextAction()).performTextClearance() }
    }

    /** Wait for an input node, not for it to acquire focus. */
    fun awaitSearchFieldInput() {
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.withCompose {
                onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    fun awaitSearchFieldFocus() {
        compose.waitUntil(timeoutMillis = 10_000) { searchFieldHasFocus() }
    }

    fun awaitSearchFieldFocusLoss() {
        compose.waitUntil(timeoutMillis = 5_000) { !searchFieldHasFocus() }
    }

    /** Focus is read from the field's semantics rather than inferred. */
    fun searchFieldHasFocus(): Boolean = runCatching {
        compose.withCompose { onNode(hasSetTextAction()).assertIsFocused() }
    }.isSuccess

    fun assertSearchFieldText(text: String) {
        compose.withCompose { onNode(hasSetTextAction()).assertTextEquals(text) }
    }

    fun assertTextDisplayed(text: String) = compose.assertTextDisplayed(text)

    fun assertTextDoesNotExist(text: String) = compose.assertTextNotExists(text)

    fun assertTextCount(text: String, count: Int) {
        compose.withCompose { onAllNodesWithText(text).assertCountEquals(count) }
    }

    fun clickText(text: String) = compose.clickText(text)

    fun textTop(text: String) = compose.withCompose {
        onNodeWithText(text).getUnclippedBoundsInRoot().top
    }

    /** A capped result has no Selected semantics node in the unmerged tree. */
    fun assertResultNotSelected(text: String) {
        compose.withCompose {
            onNode(
                isSelected() and hasAnyDescendant(hasText(text)),
                useUnmergedTree = true,
            ).assertDoesNotExist()
        }
    }

    fun assertHintBarHidden() {
        compose.withCompose { assertHintBarHidden() }
    }

    private companion object {
        const val ADD_TITLE = "Add location"
    }
}
