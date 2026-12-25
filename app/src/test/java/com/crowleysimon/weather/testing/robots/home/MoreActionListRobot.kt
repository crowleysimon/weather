package com.crowleysimon.weather.testing.robots.home

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import org.junit.Assert.assertTrue

/** Owns the unclipped root/marker geometry for the weighted MoreActionList probe. */
class MoreActionListRobot(driver: ComposeRobot) : WeatherScreenRobot(driver) {
    fun assertFollowingMarkerPinsToRootBottom(markerTag: String) {
        driver.withCompose {
            val root = onRoot().getUnclippedBoundsInRoot()
            val marker = onNodeWithTag(markerTag).getUnclippedBoundsInRoot()
            val gap = root.bottom - marker.bottom
            assertTrue("the marker must pin to the root bottom (gap=$gap)", gap < 8.dp)
        }
    }
}
