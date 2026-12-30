package com.crowleysimon.weather.testing.robots

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import com.crowleysimon.weather.ui.screens.radar.RadarViewModel

/** Layer 4 domain actions for the Radar screen over the real `MainActivity`. */
class RadarRobot(private val activity: WeatherActivityRobot) {
    private val rule get() = activity.composeRule

    val viewModel: RadarViewModel
        get() = ViewModelProvider(activity.activity)[RadarViewModel::class.java]

    /** Digit 3 is Home's Radar row; the screen takes focus itself. */
    fun openFromHome() {
        activity.press(KeyEvent.KEYCODE_3)
    }

    /** With no saved location Home shows Add location, then Radar as row 2. */
    fun openFromEmptyHome() {
        activity.press(KeyEvent.KEYCODE_2)
    }

    fun pressOk() {
        activity.press(KeyEvent.KEYCODE_DPAD_CENTER)
    }

    /** A real four-DOWN/one-UP hold, with an idle after every original event. */
    fun holdOk() {
        activity.hold(KeyEvent.KEYCODE_DPAD_CENTER) { activity.waitForIdle() }
    }

    fun nextFrame() {
        activity.press(KeyEvent.KEYCODE_DPAD_RIGHT)
    }

    fun previousFrame() {
        activity.press(KeyEvent.KEYCODE_DPAD_LEFT)
    }

    fun zoomIn() {
        activity.press(KeyEvent.KEYCODE_DPAD_UP)
    }

    fun zoomOut() {
        activity.press(KeyEvent.KEYCODE_DPAD_DOWN)
    }

    fun requestLocationCycle() {
        activity.press(KeyEvent.KEYCODE_POUND)
    }

    fun tapPauseHint() {
        rule.onNodeWithText("Pause").performClick()
    }

    fun tapFramesHint() {
        rule.onNodeWithText("Frames").performClick()
    }

    fun tapZoomHint() {
        rule.onNodeWithText("Zoom").performClick()
    }

    /** Pauses the loop via OK so a frame-time assertion has a stable frame to name. */
    fun pauseLoop() {
        activity.await("Pause")
        pressOk()
        activity.await("Play")
    }

    fun hasLoadingChip(): Boolean =
        rule.onAllNodesWithContentDescription("Loading radar…")
            .fetchSemanticsNodes()
            .isNotEmpty()

    fun assertLoadingChipDisplayed() {
        rule.onAllNodesWithContentDescription("Loading radar…")[0].assertIsDisplayed()
    }

    /**
     * Bounded settle for negative assertions: location cycling and zoom fetches
     * cross background dispatchers where no positive condition exists to poll.
     */
    fun settleForNegativeAssertion() {
        repeat(10) {
            activity.waitForIdle()
            Thread.sleep(5)
        }
    }
}
