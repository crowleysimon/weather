package com.crowleysimon.weather

import android.view.KeyEvent
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.appearance.FocusAppearanceRobot
import com.crowleysimon.weather.testing.saveSample
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * F12. Focus has to be *visible*, and never signalled by colour alone: the family
 * contract (guidelines §1) is a 2 dp border + container fill + shape morph. Until
 * now nothing asserted a pixel of it — the row's semantics can say *which* row is
 * focused (`FocusableRow`'s `Selected`), but not that the user can see it.
 *
 * The proof is a real capture: the window is rendered by Robolectric's NATIVE
 * graphics backend (the same one `RadarScreenTest` uses) and the focused row's
 * outermost stroke is read out of the image. A known opaque pixel proves the capture
 * is not the transparent image legacy graphics returns — otherwise every pixel
 * comparison here would pass vacuously.
 *
 * The discrimination is *within one row*: the focused row's top stroke must be a
 * uniform line whose colour is neither that row's fill nor the surface behind it;
 * after Down moves focus away, the same row's top band must be only background and
 * fill. A border made transparent in the focused state reddens exactly that
 * assertion, and a border that never turns off reddens the second.
 *
 * What stays on the device checklist (the row keeps its `harness-limited` flag):
 * whether the border *feels* right — 2 dp on a 270 dp-wide handset, animation feel,
 * contrast on a real panel.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FocusAppearanceFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    private val activityRobot = WeatherActivityRobot()

    @get:Rule(order = 1)
    val composeRule = activityRobot.composeRule

    private val appearance = FocusAppearanceRobot(activityRobot)

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    private val homeFirstRow = "1 Today"

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            val id = locations.addSample()
            forecasts.saveSample(locations.get(id)!!)
        }
        appearance.await(homeFirstRow)
    }

    /**
     * The focused row is painted with a border stroke the unfocused row does not
     * have. Focus is on row 1 on entry; Down hands it to row 2 — the same row 1 is
     * then captured again, so the only variable is the focus state.
     */
    @Test
    fun the_focused_row_paints_a_border_the_unfocused_row_does_not() {
        appearance.waitForIdle()

        // Known opaque pixel first: a legacy-graphics capture would be transparent
        // and every comparison below would pass against nothing.
        assertTrue("the window capture must contain opaque pixels", appearance.rootHasOpaquePixel())

        val focused = appearance.captureRow(homeFirstRow)
        assertTrue("the focused row capture must be real", focused.hasOpaquePixel)
        assertNotNull(
            "a focused row must paint a border line distinct from its fill",
            focused.borderColour,
        )

        appearance.moveFocusDown()

        val unfocused = appearance.captureRow(homeFirstRow)
        assertNull(
            "an unfocused row must not paint the focus border",
            unfocused.borderColour,
        )
    }
}
