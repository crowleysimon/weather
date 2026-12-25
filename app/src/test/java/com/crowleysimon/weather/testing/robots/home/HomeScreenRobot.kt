package com.crowleysimon.weather.testing.robots.home

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.crowleysimon.weather.testing.assertHintBarPinned as assertPinnedHintBar
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import org.junit.Assert.assertTrue

/** Semantic navigation, focus, visibility, and hint assertions for Home. */
class HomeScreenRobot(driver: ComposeRobot) : WeatherScreenRobot(driver) {
    fun awaitText(text: String) {
        waitUntil(timeoutMillis = 5_000) {
            driver.withCompose {
                onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        }
        driver.withCompose { onNodeWithText(text, substring = true).assertExists() }
    }

    fun assertTextExists(text: String) {
        driver.withCompose { onNodeWithText(text).assertExists() }
    }

    fun assertTextDisplayed(text: String, substring: Boolean = false) {
        driver.withCompose { onNodeWithText(text, substring = substring).assertIsDisplayed() }
    }

    fun assertTextCount(text: String, expected: Int, substring: Boolean = false) {
        driver.withCompose {
            onAllNodes(hasText(text, substring = substring)).assertCountEquals(expected)
        }
    }

    fun assertTagCount(tag: String, expected: Int) {
        driver.withCompose { onAllNodesWithTag(tag).assertCountEquals(expected) }
    }

    fun awaitTagCount(tag: String, expected: Int) {
        waitUntil(timeoutMillis = 5_000) {
            driver.withCompose { onAllNodesWithTag(tag).fetchSemanticsNodes().size == expected }
        }
    }

    fun clickTag(tag: String) {
        driver.withCompose { onNodeWithTag(tag).performClick() }
    }

    fun clickText(text: String) {
        driver.withCompose { onNodeWithText(text).performClick() }
    }

    fun clickDisplayedText(text: String) {
        driver.withCompose { onNodeWithText(text).assertIsDisplayed().performClick() }
    }

    fun pressDown(times: Int = 1) {
        repeat(times) { pressRootKey(Key.DirectionDown) }
    }

    fun pressOk() = pressRootKey(Key.DirectionCenter)

    fun pressThree() = pressRootKey(Key.Three)

    fun assertSelectedRow(label: String, displayed: Boolean = false) {
        driver.withCompose {
            val row = onNode(
                isSelected() and hasAnyDescendant(hasText(label)),
                useUnmergedTree = true,
            ).assertIsSelected()
            if (displayed) row.assertIsDisplayed()
        }
    }

    fun awaitSettingsRowInsideList() {
        waitUntil(timeoutMillis = 5_000) { settingsRowFitsInsideTheList() }
    }

    fun assertSettingsRowInsideList() {
        assertTrue(
            "the selected Settings row must stay fully above the pinned hint bar",
            settingsRowFitsInsideTheList(),
        )
    }

    fun assertHintBarPinned(label: String) {
        driver.withCompose { assertPinnedHintBar(label) }
    }

    /**
     * Measure against the scrollable viewport, not the root: a row below the list
     * can still be inside the root while hidden beneath the separately pinned bar.
     * Unclipped bounds are required so the clipped lazy-list edge cannot pass.
     */
    private fun settingsRowFitsInsideTheList(): Boolean = driver.withCompose {
        runCatching {
            val viewport = onNode(hasScrollAction()).getUnclippedBoundsInRoot()
            val row = onNode(
                isSelected() and hasAnyDescendant(hasText("5 Settings")),
                useUnmergedTree = true,
            ).getUnclippedBoundsInRoot()
            row.top >= viewport.top && row.bottom <= viewport.bottom + 1.dp
        }.getOrDefault(false)
    }

    private fun pressRootKey(key: Key) {
        driver.withCompose { onRoot().performKeyInput { pressKey(key) } }
    }
}
