package com.crowleysimon.weather.testing.robots.form

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.AnnotatedString
import com.crowleysimon.weather.testing.assertHintBarHidden as assertHiddenHintBar
import com.crowleysimon.weather.testing.assertHintBarPinned as assertPinnedHintBar
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot

/** Semantic field, result, focus, keyboard, and hint operations for Add location. */
class AddLocationScreenRobot(driver: ComposeRobot) : WeatherScreenRobot(driver) {
    fun awaitText(text: String) {
        waitUntil(timeoutMillis = 5_000) {
            driver.withCompose {
                onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        }
        driver.withCompose { onAllNodes(hasText(text, substring = true))[0].assertExists() }
    }

    fun enterQuery(query: String) {
        driver.withCompose { onNode(hasSetTextAction()).performTextInput(query) }
    }

    fun assertFieldFocused() {
        driver.withCompose { onNode(hasSetTextAction()).assertIsFocused() }
    }

    fun assertFieldNotFocused() {
        driver.withCompose { onNode(hasSetTextAction()).assertIsNotFocused() }
    }

    fun assertEmptyField() {
        driver.withCompose {
            onNode(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.EditableText,
                    AnnotatedString(""),
                ),
            ).assertExists()
        }
    }

    fun performImeSearch() {
        driver.withCompose { onNode(hasSetTextAction()).performImeAction() }
    }

    fun assertTextDisplayed(text: String) {
        driver.withCompose { onNodeWithText(text).assertIsDisplayed() }
    }

    fun assertTextAbsent(text: String) {
        driver.withCompose { onNodeWithText(text).assertDoesNotExist() }
    }

    fun assertTextCount(text: String, expected: Int) {
        driver.withCompose { onAllNodesWithText(text).assertCountEquals(expected) }
    }

    fun clickText(text: String) {
        driver.withCompose { onNodeWithText(text).performClick() }
    }

    fun pressDown(times: Int = 1) {
        repeat(times) { pressRootKey(Key.DirectionDown) }
    }

    fun pressUp() = pressRootKey(Key.DirectionUp)

    fun pressOk() = pressRootKey(Key.DirectionCenter)

    fun assertHintBarPinned(label: String) {
        driver.withCompose { assertPinnedHintBar(label) }
    }

    fun assertHintBarHidden() {
        driver.withCompose { assertHiddenHintBar() }
    }

    private fun pressRootKey(key: Key) {
        driver.withCompose { onRoot().performKeyInput { pressKey(key) } }
    }
}
