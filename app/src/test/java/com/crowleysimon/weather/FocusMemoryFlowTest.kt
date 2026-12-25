package com.crowleysimon.weather

import android.view.KeyEvent
import com.crowleysimon.weather.data.ForecastDao
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.MutableTestClock
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.robots.host.FocusMemoryRobot
import com.crowleysimon.weather.testing.saveSample
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Focus memory (F01): a screen is left and visited again and the row the user was on
 * is still the highlighted one.
 *
 * The mechanism is three pieces that only exist together in the running app:
 * `WeatherRoot`'s `SaveableStateHolder` keyed by `Screen.saveKey()`, and each
 * screen's `rememberSaveable` selection (Home's Settings row, Settings row 4,
 * Locations row 2, About's third paragraph, Today's fourth hour and Week's fourth
 * day are what this file leaves behind). No screen test can see the whole path — a
 * screen hosted alone never leaves the composition — and no key test
 * asserted the highlight after a revisit; `NavigatorTest` only pins the save-key
 * *strings*.
 *
 * The probe is the `Selected` semantics `FocusableRow` publishes for
 * `index == selectedIndex && hasFocus`, so "which row is highlighted" is asserted
 * rather than inferred from a scroll or a colour. Locations goes one step further
 * and activates the restored row with OK, because a restored highlight that is not
 * the live selection would be decoration.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class FocusMemoryFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    private val activityRobot = WeatherActivityRobot()

    @get:Rule(order = 1)
    val composeRule = activityRobot.composeRule

    private val focus = FocusMemoryRobot(activityRobot)

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var forecastDao: ForecastDao

    /** The graph's clock, pinned before the four-row seed so both screens share one day. */
    @Inject
    lateinit var clock: MutableTestClock

    private val homeFirstRow = "1 Today"
    private val settingsFirstRow = "1 Refresh interval:"

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            val id = locations.addSample()
            forecasts.saveSample(locations.get(id)!!)
        }
        focus.await(homeFirstRow)
    }

    // ---------------------------------------------------------------- finite

    /**
     * Home is left with Settings highlighted, Settings is opened with OK, and Back
     * returns Home to that same row rather than the first one.
     */
    @Test
    fun home_restores_the_row_it_was_left_on() {
        focus.down(4)
        focus.assertRowSelected("5 Settings")

        focus.press(KeyEvent.KEYCODE_DPAD_CENTER)
        focus.await(settingsFirstRow, substring = true)

        focus.back()
        focus.await(homeFirstRow)

        focus.assertRowSelected("5 Settings")
    }

    /**
     * Home is left from Radar at a short viewport, where showing row 3 forced the
     * list to scroll, so the return restores both the row and the list offset.
     * `DpadList` then scrolls the restored row to the top, which used to consume
     * every pixel of overflow and trim the conditions block's top edge (0013).
     * The block and row 3 both fit at offset 0 at this height, so nothing should
     * scroll and the block must stay whole.
     */
    @Test
    @Config(qualifiers = "w320dp-h620dp")
    fun home_keeps_the_conditions_block_in_view_when_a_restored_row_is_selected() {
        focus.await("9.7°")

        focus.down(2)
        focus.assertRowSelected("3 Radar")
        focus.press(KeyEvent.KEYCODE_DPAD_CENTER)
        focus.await("No radar frames")

        focus.back()
        focus.await(homeFirstRow)
        focus.waitForIdle()

        focus.assertRowSelected("3 Radar")
        focus.awaitConditionsBlockInsideList()
        assertTrue(
            "the conditions block must not be dragged above the list viewport",
            focus.conditionsBlockStartsInsideTheList(),
        )
        focus.assertTextDisplayed("Overcast")
    }

    /**
     * Settings to row 4, Back to Home, back in through the real digit — the row must
     * still be the highlighted one, and row 1 must not be.
     */
    @Test
    fun settings_restores_the_row_it_was_left_on() {
        focus.openSettings()

        focus.down(3)
        focus.assertRowSelected("4 Clear tile cache")

        focus.back()
        focus.await(homeFirstRow)
        focus.openSettings()

        focus.assertRowSelected("4 Clear tile cache")
        // Row 1 is not the selected row — and it has to exist to be asserted at all.
        focus.assertRowNotSelected("1 Refresh interval: 1 hour")
    }

    /**
     * Locations to row 2, out and back, and then the restored highlight is used: OK
     * has to activate the *restored* row, not whatever the list reopened on.
     */
    @Test
    fun locations_restores_the_row_it_was_left_on() {
        runBlocking { locations.addCanberra() }
        focus.press(KeyEvent.KEYCODE_STAR)
        focus.await("1 Wollongong", substring = true)

        focus.down(1)
        focus.assertRowSelected("2 Canberra, Australian Capital Territory")

        focus.back()
        focus.await(homeFirstRow)
        focus.press(KeyEvent.KEYCODE_STAR)
        focus.await("1 Wollongong", substring = true)

        focus.assertRowSelected("2 Canberra, Australian Capital Territory")
        focus.press(KeyEvent.KEYCODE_DPAD_CENTER)
        focus.await("2 Canberra, Australian Capital Territory · Active")
    }

    /**
     * About scrolls, so its highlight is a scroll position as much as a selection:
     * to the third paragraph, out, back in from Settings' still-restored About row,
     * and the third paragraph is the selected block again.
     */
    @Test
    fun about_restores_the_paragraph_it_was_left_on() {
        focus.openAbout()

        focus.down(2)
        focus.assertRowSelected("Radar data © Bureau of Meteorology", substring = true)

        focus.back()
        focus.await(settingsFirstRow, substring = true)

        // Settings kept its own highlight on the About row, so OK reopens About.
        focus.press(KeyEvent.KEYCODE_DPAD_CENTER)
        focus.await("This app requests no phone permissions.")

        focus.assertRowSelected("Radar data © Bureau of Meteorology", substring = true)
    }

    /**
     * The read-only lists are long enough that losing the row means scrolling back:
     * three Downs leave Today on its fourth hour and Week on its fourth day, and
     * Back plus the same digit must return to that row, not row one.
     */
    @Test
    fun today_and_week_restore_the_row_they_were_left_on() {
        focus.seedFourRowDay(locations, forecastDao, clock)

        focus.press(KeyEvent.KEYCODE_1)
        focus.await("Today")
        focus.await("32.0°", substring = true)
        focus.down(3)
        focus.assertRowSelected("4 am · 35.0°", substring = true)

        focus.back()
        focus.await(homeFirstRow)
        focus.press(KeyEvent.KEYCODE_1)
        focus.await("Today")
        focus.await("35.0°", substring = true)
        focus.assertRowSelected("4 am · 35.0°", substring = true)

        focus.back()
        focus.await(homeFirstRow)
        focus.press(KeyEvent.KEYCODE_2)
        focus.await("Week")
        focus.await("Today · 20°/8°")
        focus.down(3)
        focus.assertRowSelected("Thu · 23°/11°")

        focus.back()
        focus.await(homeFirstRow)
        focus.press(KeyEvent.KEYCODE_2)
        focus.await("Week")
        focus.await("Thu · 23°/11°")
        focus.assertRowSelected("Thu · 23°/11°")
    }
}
