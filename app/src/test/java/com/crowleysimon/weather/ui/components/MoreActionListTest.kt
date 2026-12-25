package com.crowleysimon.weather.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.crowleysimon.weather.testing.robots.ScreenTestHarness
import com.crowleysimon.weather.testing.robots.home.MoreActionListRobot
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
    val screen = ScreenTestHarness()

    private val list = MoreActionListRobot(screen)

    @Test
    fun theListFillsItsWeightedSlotSoAFollowingBarPinsToTheBottom() {
        screen.setContent {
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

        list.assertFollowingMarkerPinsToRootBottom("bar")
    }
}
