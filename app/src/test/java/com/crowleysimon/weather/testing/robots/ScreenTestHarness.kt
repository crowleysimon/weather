package com.crowleysimon.weather.testing.robots

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.crowleysimon.weather.MainActivity
import com.crowleysimon.weather.testing.dispatchKey
import com.crowleysimon.weather.testing.holdKey
import org.junit.rules.TestRule

/** UI mechanics owned by a screen driver, not a test's external behavior. */
open class ComposeRobot(private val composeRule: ComposeTestRule) : TestRule by composeRule {
    fun waitForIdle() = composeRule.waitForIdle()
    fun waitUntil(timeoutMillis: Long, predicate: () -> Boolean) =
        composeRule.waitUntil(timeoutMillis, predicate)
    fun setContent(content: @Composable () -> Unit) {
        check(composeRule is ComposeContentTestRule) { "The activity supplies its own content" }
        composeRule.setContent(content)
    }
    fun advanceTimeBy(milliseconds: Long) = composeRule.mainClock.advanceTimeBy(milliseconds)
    fun advanceTimeByFrame() = composeRule.mainClock.advanceTimeByFrame()
    fun nodeWithText(text: String, substring: Boolean = false) =
        composeRule.onNodeWithText(text, substring = substring)
    fun nodesWithText(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring)
    fun nodeWithTag(tag: String, useUnmergedTree: Boolean = false) =
        composeRule.onNodeWithTag(tag, useUnmergedTree = useUnmergedTree)
    fun nodesWithTag(tag: String) = composeRule.onAllNodesWithTag(tag)
    fun textExists(text: String, substring: Boolean = false) =
        nodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty()
    fun textCount(text: String, substring: Boolean = false) =
        nodesWithText(text, substring).fetchSemanticsNodes().size
    fun tagCount(tag: String) = nodesWithTag(tag).fetchSemanticsNodes().size
    fun assertTextExists(text: String, substring: Boolean = false) =
        nodeWithText(text, substring).assertExists()
    fun assertTextNotExists(text: String, substring: Boolean = false) =
        nodeWithText(text, substring).assertDoesNotExist()
    fun assertTextDisplayed(text: String, substring: Boolean = false) =
        nodeWithText(text, substring).assertIsDisplayed()
    fun clickText(text: String, substring: Boolean = false) = nodeWithText(text, substring).performClick()
    fun clickTag(tag: String) = nodeWithTag(tag).performClick()
    fun pressText(key: Key, text: String, substring: Boolean = false) {
        nodeWithText(text, substring).performKeyInput { pressKey(key) }
    }
    fun pressTag(key: Key, tag: String) {
        nodeWithTag(tag).performKeyInput { pressKey(key) }
    }
    fun pressRoot(key: Key) {
        withCompose { onRoot().performKeyInput { pressKey(key) } }
    }
    /** Exact selector operations for domain helpers. Tests must not use this. */
    fun <T> withCompose(action: ComposeTestRule.() -> T): T = composeRule.action()
}

open class ScreenTestHarness : ComposeRobot(createComposeRule())

class WeatherActivityRobot(
    val composeRule: androidx.compose.ui.test.junit4.AndroidComposeTestRule<
        ActivityScenarioRule<MainActivity>, MainActivity> = createAndroidComposeRule(),
) : TestRule by composeRule {
    val activity: MainActivity get() = composeRule.activity
    val scenario get() = composeRule.activityRule.scenario
    fun waitForIdle() = composeRule.waitForIdle()
    fun waitUntil(timeoutMillis: Long, predicate: () -> Boolean) =
        composeRule.waitUntil(timeoutMillis, predicate)
    fun advanceTimeBy(milliseconds: Long) = composeRule.mainClock.advanceTimeBy(milliseconds)
    fun advanceTimeByFrame() = composeRule.mainClock.advanceTimeByFrame()
    fun recreate() = scenario.recreate()
    fun onActivity(action: (MainActivity) -> Unit) = scenario.onActivity(action)
    fun back() = scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    /** Dispatch through the real activity without hiding timing policy. */
    fun dispatchKey(keyCode: Int, repeatCount: Int = 0): Boolean =
        activity.dispatchKey(keyCode, repeatCount)
    fun holdKey(keyCode: Int, repeats: Int = 3, between: (Int) -> Unit = {}) =
        activity.holdKey(keyCode, repeats, between)
    fun <T> withCompose(action: ComposeTestRule.() -> T): T = composeRule.action()
}

/** A per-activity/per-screen facade; all semantic operations remain robot-owned. */
open class WeatherScreenRobot(
    protected val driver: ComposeRobot,
) {
    fun waitForIdle() = driver.waitForIdle()
    fun waitUntil(timeoutMillis: Long, predicate: () -> Boolean) =
        driver.waitUntil(timeoutMillis, predicate)
    fun <T> withCompose(action: ComposeTestRule.() -> T): T = driver.withCompose(action)
}

/** Opt-in legacy window host. Use only in the dialog test whose rationale is preserved. */
@Suppress("DEPRECATION")
class LegacyDialogActivityRobot(
    val composeRule: androidx.compose.ui.test.junit4.AndroidComposeTestRule<
        ActivityScenarioRule<MainActivity>, MainActivity> =
        androidx.compose.ui.test.junit4.createAndroidComposeRule(),
) : TestRule by composeRule {
    val activity: MainActivity get() = composeRule.activity
    fun waitForIdle() = composeRule.waitForIdle()
    fun waitUntil(timeoutMillis: Long, predicate: () -> Boolean) =
        composeRule.waitUntil(timeoutMillis, predicate)
    fun dispatchKey(keyCode: Int, repeatCount: Int = 0): Boolean =
        activity.dispatchKey(keyCode, repeatCount)
    fun <T> withCompose(action: ComposeTestRule.() -> T): T = composeRule.action()
}
