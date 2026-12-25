package com.crowleysimon.weather.testing.robots.insets

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets as OverriddenWindowInsets
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.crowleysimon.weather.testing.robots.ComposeRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.WeatherScreenRobot
import com.crowleysimon.weather.ui.WeatherRoot
import com.crowleysimon.weather.ui.nav.AppController
import com.crowleysimon.weather.ui.nav.Navigator
import com.crowleysimon.weather.ui.theme.WeatherTheme

/** The three original native pixel samples, all from one root capture. */
data class HintBarEdgeToEdgePixels(
    val bottom: Color,
    val insideTheHintBar: Color,
    val screenBackground: Color,
)

/** Real WeatherRoot fixture with injected navigation insets and a native root capture. */
class HintBarEdgeToEdgeRobot(
    private val activity: WeatherActivityRobot,
) : WeatherScreenRobot(ComposeRobot(activity.composeRule)) {
    fun captureHintBarWithNavigationInset(): HintBarEdgeToEdgePixels {
        val navigator = Navigator()
        val controller = AppController(navigator = navigator, cycleActiveLocation = { false })
        val navBarPx = 96

        activity.onActivity { currentActivity ->
            currentActivity.setContent {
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
        // Empty Home has only the Locations hint, so the dock tag is the stable signal.
        withCompose {
            waitUntilAtLeastOneExists(hasTestTag("hint-bar"), timeoutMillis = 5_000)
        }

        val pixels = withCompose { onRoot().captureToImage().toPixelMap() }
        val centre = pixels.width / 2
        return HintBarEdgeToEdgePixels(
            bottom = pixels[centre, pixels.height - 2],
            insideTheHintBar = pixels[centre, pixels.height - navBarPx - 2],
            screenBackground = pixels[pixels.width - 2, 2],
        )
    }
}
