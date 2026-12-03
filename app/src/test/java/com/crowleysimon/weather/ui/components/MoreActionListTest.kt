package com.crowleysimon.weather.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * `LocationsMoreScreen` hands this list `Modifier.weight(1f)` so the screen's
 * HintBar pins to the bottom. The list is therefore the one content composable in
 * Weather that receives the weight through a wrapper: if `MoreActionList` drops the
 * modifier, the Column has no weighted child and the bar floats under the two short
 * rows — the Settings/Setup defect of 2026-10-04, one layer down. The tagged marker
 * after the list is the probe.
 */
@RunWith(RobolectricTestRunner::class)
class MoreActionListTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun theListFillsItsWeightedSlotSoAFollowingBarPinsToTheBottom() {
        composeRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.fillMaxSize()) {
                    MoreActionList(
                        actions = listOf(
                            MoreAction("one", "1 One", {}),
                            MoreAction("two", "2 Two", {}),
                        ),
                        selectedIndex = 0,
                        onSelectedIndexChange = {},
                        modifier = Modifier.weight(1f),
                    )
                    Text("bar", modifier = Modifier.testTag("bar"))
                }
            }
        }

        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val marker = composeRule.onNodeWithTag("bar").getUnclippedBoundsInRoot()
        val gap = root.bottom - marker.bottom
        assertTrue("the marker must pin to the root bottom (gap=$gap)", gap < 8.dp)
    }
}
