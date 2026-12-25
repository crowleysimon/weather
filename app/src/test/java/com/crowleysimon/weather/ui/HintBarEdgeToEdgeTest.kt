package com.crowleysimon.weather.ui

import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.insets.HintBarEdgeToEdgeRobot
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Edge-to-edge defect: the hint bar's rounded box sat above the navigation-bar
 * inset and the screen background showed through the strip below it. The root now
 * leaves the bottom inset to the hint bar, whose background owns it, so its colour
 * reaches the bottom of the screen.
 *
 * Falsified by padding the root's bottom again (the bottom row then renders the
 * screen background) or by dropping the bar's inset padding (the bar no longer
 * covers the strip, so the "inside the bar" sample itself becomes background):
 * either way the colour comparison fails.
 *
 * Hosts the real [WeatherRoot] on [Screen.Home] (which carries non-obvious hardware
 * hints, so the dock is visible), wrapped as `MainActivity` wraps it (`WeatherTheme`
 * + `Surface`), with navigation-bar insets injected via
 * `DeviceConfigurationOverride.WindowInsets` because Robolectric windows have no
 * system bars.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HintBarEdgeToEdgeTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    private val activityRobot = WeatherActivityRobot()

    @get:Rule(order = 1)
    val composeRule = activityRobot.composeRule

    private val insets = HintBarEdgeToEdgeRobot(activityRobot)

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun theHintBarBackgroundReachesTheBottomOfTheScreen() {
        val pixels = insets.captureHintBarWithNavigationInset()

        assertNotEquals(
            "the screen background must be visible somewhere other than the bar",
            pixels.screenBackground,
            pixels.insideTheHintBar,
        )
        assertEquals(
            "the hint bar's colour must extend down to the bottom of the screen",
            pixels.insideTheHintBar,
            pixels.bottom,
        )
    }
}
