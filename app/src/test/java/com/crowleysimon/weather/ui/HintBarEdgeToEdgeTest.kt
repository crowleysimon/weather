package com.crowleysimon.weather.ui

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets as OverriddenWindowInsets
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.crowleysimon.weather.MainActivity
import com.crowleysimon.weather.ui.nav.AppController
import com.crowleysimon.weather.ui.nav.Navigator
import com.crowleysimon.weather.ui.theme.WeatherTheme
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

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun theHintBarBackgroundReachesTheBottomOfTheScreen() {
        val navigator = Navigator()
        val controller = AppController(navigator = navigator, cycleActiveLocation = { false })

        val navBarPx = 96
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.OverriddenWindowInsets(
                        WindowInsetsCompat.Builder()
                            .setInsets(
                                WindowInsetsCompat.Type.navigationBars(),
                                Insets.of(0, 0, 0, navBarPx),
                            )
                            .build(),
                    ),
                ) {
                    WeatherTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            WeatherRoot(navigator = navigator, controller = controller)
                        }
                    }
                }
            }
        }
        // Wait for the dock itself, not one hint: with no saved place Home
        // shows only `* Locations`, so Call Refresh is legitimately absent.
        composeRule.waitUntilAtLeastOneExists(
            hasTestTag("hint-bar"),
            timeoutMillis = 5_000,
        )

        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val centre = pixels.width / 2
        val bottom = pixels[centre, pixels.height - 2]
        // Inset above the bottom edge: inside the hint bar whether or not the
        // bar covers the navigation-bar strip (its text sits above it either
        // way), so this is the bar's own colour.
        val insideTheHintBar = pixels[centre, pixels.height - navBarPx - 2]
        val screenBackground = pixels[pixels.width - 2, 2]

        assertNotEquals(
            "the screen background must be visible somewhere other than the bar",
            screenBackground,
            insideTheHintBar,
        )
        assertEquals(
            "the hint bar's colour must extend down to the bottom of the screen",
            insideTheHintBar,
            bottom,
        )
    }
}
