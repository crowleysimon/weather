package com.crowleysimon.weather.testing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import org.junit.Assert.assertTrue

/**
 * Hosts a screen the way WeatherRoot does: a full-height Column. Screens that wrap
 * their content would otherwise hide the floating-HintBar bug from tests.
 */
@Composable
fun ScreenHost(content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) { content() }
}

/** Fails when the hint bar's row is not near the bottom of the composition. */
fun SemanticsNodeInteractionsProvider.assertHintBarPinned(label: String) {
    val root = onRoot().getUnclippedBoundsInRoot()
    val hint = onNodeWithText(label).getUnclippedBoundsInRoot()
    val gap = (root.bottom - hint.bottom).value
    assertTrue("hint bar is ${gap}dp above the bottom", gap < 16f)
}

/** Fails when the hint bar dock is rendered on a screen with no non-obvious hints. */
fun SemanticsNodeInteractionsProvider.assertHintBarHidden() {
    onAllNodesWithTag("hint-bar").assertCountEquals(0)
}
