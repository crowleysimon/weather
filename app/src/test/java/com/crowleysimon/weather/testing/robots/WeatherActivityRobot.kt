package com.crowleysimon.weather.testing.robots

import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.crowleysimon.weather.MainActivity
import com.crowleysimon.weather.testing.dispatchKey
import com.crowleysimon.weather.testing.holdKey
import org.junit.rules.TestRule

/** Real-activity key-dispatch and wait driver for Layer 4 `MainActivity` flow tests. */
class WeatherActivityRobot(
    val composeRule: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity> =
        createAndroidComposeRule(),
) : TestRule by composeRule {
    val activity: MainActivity get() = composeRule.activity
    val scenario get() = composeRule.activityRule.scenario
    val isFinishing: Boolean get() = activity.isFinishing

    fun waitForIdle() = composeRule.waitForIdle()

    fun waitUntil(
        timeoutMillis: Long = 10_000,
        conditionDescription: String? = null,
        condition: () -> Boolean,
    ) {
        if (conditionDescription != null) {
            composeRule.waitUntil(
                conditionDescription = conditionDescription,
                timeoutMillis = timeoutMillis,
                condition = condition,
            )
        } else {
            composeRule.waitUntil(timeoutMillis = timeoutMillis, condition = condition)
        }
    }

    fun await(text: String, substring: Boolean = false, timeoutMillis: Long = 10_000) {
        composeRule.waitUntil(timeoutMillis = timeoutMillis) {
            composeRule.onAllNodesWithText(text, substring = substring)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    /**
     * Dispatches a real key press through `Activity.dispatchKeyEvent`.
     * Set [settle] to false when the caller must inspect the post-key state
     * before an extra composition idle.
     */
    fun press(keyCode: Int, repeatCount: Int = 0, settle: Boolean = true): Boolean {
        val consumed = activity.dispatchKey(keyCode, repeatCount)
        if (settle) waitForIdle()
        return consumed
    }

    /** Dispatches a real `DOWN(0)..DOWN(repeats), UP(repeats)` hold sequence. */
    fun hold(keyCode: Int, repeats: Int = 3, between: (Int) -> Unit = {}) {
        activity.holdKey(keyCode, repeats, between)
    }

    fun back(settle: Boolean = false) {
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        if (settle) waitForIdle()
    }

    fun recreate() = scenario.recreate()

    fun onActivity(action: (MainActivity) -> Unit) = scenario.onActivity(action)

    fun <T> runOnUiThread(action: () -> T): T = composeRule.runOnUiThread(action)
}
