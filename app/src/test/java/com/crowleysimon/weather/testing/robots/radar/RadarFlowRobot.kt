package com.crowleysimon.weather.testing.robots.radar

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.lifecycle.ViewModelProvider
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import com.crowleysimon.weather.ui.screens.radar.RadarViewModel

/** Radar flow D-pad, hint actions, and semantic queries on the real activity. */
class RadarFlowRobot(
    private val activity: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(activity.composeRule)) {
    val viewModel: RadarViewModel
        get() = ViewModelProvider(activity.activity)[RadarViewModel::class.java]

    val seededFrameCount: Int
        get() = SEEDED_FRAMES.size

    private fun press(keyCode: Int) {
        activity.dispatchKey(keyCode)
        waitForIdle()
    }

    /** Digit 3 is Home's Radar row; the screen takes focus itself. */
    fun openFromHome() = press(KeyEvent.KEYCODE_3)

    /** With no saved location Home shows Add location, then Radar as row 2. */
    fun openFromEmptyHome() = press(KeyEvent.KEYCODE_2)

    fun pressOk() = press(KeyEvent.KEYCODE_DPAD_CENTER)

    fun nextFrame() = press(KeyEvent.KEYCODE_DPAD_RIGHT)

    fun previousFrame() = press(KeyEvent.KEYCODE_DPAD_LEFT)

    fun zoomIn() = press(KeyEvent.KEYCODE_DPAD_UP)

    fun zoomOut() = press(KeyEvent.KEYCODE_DPAD_DOWN)

    fun requestLocationCycle() = press(KeyEvent.KEYCODE_POUND)

    /** A real four-DOWN/one-UP hold, with an idle after every original event. */
    fun holdOk() {
        activity.holdKey(KeyEvent.KEYCODE_DPAD_CENTER) { waitForIdle() }
    }

    fun tapPauseHint() = driver.clickText("Pause")

    fun tapFramesHint() = driver.clickText("Frames")

    fun tapZoomHint() = driver.clickText("Zoom")

    fun backToHome() {
        activity.back()
        waitForIdle()
    }

    fun awaitText(text: String, substring: Boolean = false) {
        waitUntil(timeoutMillis = 10_000) { textExists(text, substring) }
    }

    /** Preserve the original diagnostic for a condition-based integration wait. */
    fun waitUntil(
        conditionDescription: String,
        timeoutMillis: Long,
        predicate: () -> Boolean,
    ) = withCompose {
        waitUntil(
            conditionDescription = conditionDescription,
            timeoutMillis = timeoutMillis,
            condition = predicate,
        )
    }

    fun textExists(text: String, substring: Boolean = false): Boolean =
        driver.textExists(text, substring)

    fun assertTextDisplayed(text: String, substring: Boolean = false) =
        driver.assertTextDisplayed(text, substring)

    fun timeTextCount(text: String): Int = driver.textCount(text, substring = true)

    fun hasLoadingChip(): Boolean = loadingChipCount() > 0

    fun assertLoadingChipDisplayed() {
        withCompose { onAllNodesWithContentDescription("Loading radar…")[0].assertIsDisplayed() }
    }

    private fun loadingChipCount(): Int = withCompose {
        onAllNodesWithContentDescription("Loading radar…").fetchSemanticsNodes().size
    }

    /** Pause with OK so a frame-time assertion has a stable frame to name. */
    fun pauseLoop() {
        awaitText("Pause")
        pressOk()
        awaitText("Play")
    }

    /** The frame time currently on screen, read from the header (unique per frame). */
    fun currentFrameTime(): String = SEEDED_FRAMES.single { time ->
        textExists("Wollongong · $time", substring = true)
    }

    fun nextSeededFrame(time: String): String =
        SEEDED_FRAMES[(SEEDED_FRAMES.indexOf(time) + 1) % SEEDED_FRAMES.size]

    /**
     * The original bounded settle for negative assertions. Location cycling and
     * zoom fetches cross background dispatchers, so one idle could false-pass an
     * assertion that no mutation occurred. There is no positive condition to poll.
     */
    fun settleForNegativeAssertion() {
        repeat(10) {
            waitForIdle()
            Thread.sleep(5)
        }
    }

    private companion object {
        /** The three seeded frames' local times, in play order. */
        val SEEDED_FRAMES = listOf("1:40 am", "2:40 am", "3:40 am")
    }
}
