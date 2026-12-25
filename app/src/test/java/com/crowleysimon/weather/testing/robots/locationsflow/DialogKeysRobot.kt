package com.crowleysimon.weather.testing.robots.locationsflow

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.crowleysimon.weather.testing.robots.LegacyDialogActivityRobot

/**
 * Real activity navigation to the confirmation, plus key input targeted at its window.
 *
 * The legacy non-v2 activity rule is intentional: it is the rule whose Compose key
 * delivery reaches this dialog window under Robolectric.
 */
class DialogKeysRobot(
    private val activity: LegacyDialogActivityRobot,
) {
    fun await(text: String, substring: Boolean = false) {
        activity.waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    fun matches(text: String, substring: Boolean = false): Boolean = activity.withCompose {
        onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
    }

    fun waitForIdle() = activity.waitForIdle()

    /** One real key press through the activity, then let the composition settle. */
    private fun press(keyCode: Int) {
        activity.dispatchKey(keyCode)
        activity.waitForIdle()
    }

    fun pressPound() = press(KeyEvent.KEYCODE_POUND)

    /** The delete confirmation, opened with keys from the More screen. */
    fun openDeleteDialog() {
        press(KeyEvent.KEYCODE_STAR)
        await("1 Wollongong", substring = true)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_STAR)
        await("1 Set as active")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        await("2 Delete")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("Delete location?")
    }

    fun assertTextDisplayed(text: String) {
        activity.withCompose { onNodeWithText(text).assertIsDisplayed() }
    }

    fun assertCancelFocused() {
        activity.withCompose { onNodeWithText("Cancel").assertIsFocused() }
    }

    fun assertDeleteFocused() {
        activity.withCompose { onNodeWithText("Delete").assertIsFocused() }
    }

    fun pressRightOnCancel() {
        activity.withCompose { onNodeWithText("Cancel").performKeyInput { pressKey(Key.DirectionRight) } }
    }

    fun pressLeftOnDelete() {
        activity.withCompose { onNodeWithText("Delete").performKeyInput { pressKey(Key.DirectionLeft) } }
    }

    fun pressCenterOnCancel() {
        activity.withCompose { onNodeWithText("Cancel").performKeyInput { pressKey(Key.DirectionCenter) } }
    }

    fun pressCenterOnDelete() {
        activity.withCompose { onNodeWithText("Delete").performKeyInput { pressKey(Key.DirectionCenter) } }
    }

    fun pressBackOnCancel() {
        activity.withCompose { onNodeWithText("Cancel").performKeyInput { pressKey(Key.Back) } }
    }

    fun pressCallOnCancel() {
        activity.withCompose { onNodeWithText("Cancel").performKeyInput { pressKey(Key.Call) } }
    }

    fun awaitDialogDismissed() {
        activity.waitUntil(timeoutMillis = 10_000) { !matches("Delete location?") }
    }

    fun clickDeleteRow() {
        activity.withCompose { onNodeWithText("2 Delete").performClick() }
    }
}
