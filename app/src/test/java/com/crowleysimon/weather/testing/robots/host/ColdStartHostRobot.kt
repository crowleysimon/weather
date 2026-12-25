package com.crowleysimon.weather.testing.robots.host

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import com.crowleysimon.weather.MainActivity
import com.crowleysimon.weather.testing.robots.ComposeRobot

/** Empty-composition v2 host for a manually launched, pre-seeded MainActivity. */
class ColdStartHostRobot {
    val composeRule = createEmptyComposeRule()
    private val driver = ComposeRobot(composeRule)

    fun restoreClockAutoAdvance() {
        composeRule.mainClock.autoAdvance = true
    }

    /** Keep the scenario, held clock, first frame, and subsequent reads in one original scope. */
    fun assertSavedLocationSkipsEmptyHomeDuringColdStart() {
        composeRule.mainClock.autoAdvance = false

        ActivityScenario.launch(MainActivity::class.java).use {
            driver.advanceTimeByFrame()

            assertEmptyHomeMessageCount("No saved location", 0)
            assertEmptyHomeMessageCount("Press OK to add one", 0)
            driver.assertTextExists("Loading…")

            composeRule.mainClock.autoAdvance = true
            await("Manly, New South Wales")
            driver.assertTextDisplayed("Manly, New South Wales")

            await("9.7°")
            driver.assertTextDisplayed("9.7°")
            assertEmptyHomeMessageCount("No saved location", 0)
        }
    }

    private fun await(text: String) {
        driver.waitUntil(timeoutMillis = 10_000) { driver.textExists(text) }
    }

    private fun assertEmptyHomeMessageCount(text: String, count: Int) {
        driver.withCompose { onAllNodesWithText(text).assertCountEquals(count) }
    }
}
