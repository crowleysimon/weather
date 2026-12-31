package com.crowleysimon.weather

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.weather.data.DailyEntity
import com.crowleysimon.weather.data.ForecastDao
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.HourlyEntity
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.MutableTestClock
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.robots.HomeRobot
import com.crowleysimon.weather.testing.robots.LocationsRobot
import com.crowleysimon.weather.testing.robots.SettingsRobot
import com.crowleysimon.weather.testing.robots.WeatherActivityRobot
import com.crowleysimon.weather.testing.saveSample
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.LocalDate
import java.time.ZoneId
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

    private val home = HomeRobot(activityRobot)
    private val locationsScreen = LocationsRobot(activityRobot)
    private val settingsScreen = SettingsRobot(activityRobot)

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
        home.awaitReady()
    }

    private fun down(times: Int) = repeat(times) { activityRobot.press(KeyEvent.KEYCODE_DPAD_DOWN) }

    /**
     * True while the current-conditions headline starts below the list's top edge.
     * boundsInRoot retains the block's position even when the list clips it.
     */
    private fun conditionsBlockStartsInsideTheList(): Boolean {
        val viewport = composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
            .firstOrNull() ?: return false
        val temperature = composeRule.onAllNodesWithText("9.7°").fetchSemanticsNodes()
            .firstOrNull() ?: return false
        return temperature.boundsInRoot.top > viewport.boundsInRoot.top
    }

    /**
     * Four real hourly and daily rows from an early-morning pinned clock. The fixed
     * instant keeps both read-only screens' labels independent of the wall clock.
     */
    private fun seedFourRowDay() {
        val midnight = LocalDate.of(2026, 9, 21)
            .atStartOfDay(ZoneId.of("Australia/Sydney"))
            .toInstant()
        clock.set(midnight.plusSeconds(300))
        val id = runBlocking { locations.allActive().single().id }
        runBlocking {
            forecastDao.deleteForecastFor(id)
            forecastDao.putHourly(
                (1..4).map { hour ->
                    HourlyEntity(
                        locationId = id,
                        startEpochMs = midnight.plusSeconds(hour * 3_600L).toEpochMilli(),
                        temperatureC = 31.0 + hour,
                        precipMm = 0.0,
                        precipProbabilityPct = 5,
                        weatherCode = 3,
                    )
                },
            )
            forecastDao.putDaily(
                (0..3).map { day ->
                    DailyEntity(
                        locationId = id,
                        dateEpochMs = midnight.plusSeconds(day * 86_400L).toEpochMilli(),
                        tempMinC = 8.0 + day,
                        tempMaxC = 20.0 + day,
                        precipMm = 0.0,
                        precipProbabilityMaxPct = 5,
                        weatherCode = 3,
                    )
                },
            )
        }
    }

    // ---------------------------------------------------------------- finite

    /**
     * Home is left with Radar highlighted, Radar is opened with OK, and Back
     * returns Home to that same row rather than the first one.
     */
    @Test
    fun home_restores_the_row_it_was_left_on() {
        down(2)
        home.assertRowSelected("3 Radar")

        activityRobot.press(KeyEvent.KEYCODE_DPAD_CENTER)
        activityRobot.await("No radar frames")

        activityRobot.back()
        activityRobot.await(homeFirstRow)

        home.assertRowSelected("3 Radar")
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
        activityRobot.await("9.7°")

        down(2)
        home.assertRowSelected("3 Radar")
        activityRobot.press(KeyEvent.KEYCODE_DPAD_CENTER)
        activityRobot.await("No radar frames")

        activityRobot.back()
        activityRobot.await(homeFirstRow)
        activityRobot.waitForIdle()

        home.assertRowSelected("3 Radar")
        activityRobot.waitUntil(timeoutMillis = 5_000) { conditionsBlockStartsInsideTheList() }
        assertTrue(
            "the conditions block must not be dragged above the list viewport",
            conditionsBlockStartsInsideTheList(),
        )
        composeRule.onNodeWithText("Overcast").assertIsDisplayed()
    }

    /**
     * Settings to row 4, Back to Home, back in through the real digit — the row must
     * still be the highlighted one, and row 1 must not be.
     */
    @Test
    fun settings_restores_the_row_it_was_left_on() {
        settingsScreen.openSettings()

        down(3)
        settingsScreen.assertRowSelected("4 Clear tile cache")

        activityRobot.back()
        activityRobot.await("2 Settings")
        activityRobot.back()
        activityRobot.await(homeFirstRow)
        settingsScreen.openSettings()

        settingsScreen.assertRowSelected("4 Clear tile cache")
        // Row 1 is not the selected row — and it has to exist to be asserted at all.
        settingsScreen.assertRowNotSelected("1 Refresh interval: 1 hour")
    }

    /**
     * Locations to row 2, out and back, and then the restored highlight is used: OK
     * has to activate the *restored* row, not whatever the list reopened on.
     */
    @Test
    fun locations_restores_the_row_it_was_left_on() {
        runBlocking { locations.addCanberra() }
        locationsScreen.openLocations("1 Wollongong", substring = true)

        down(1)
        locationsScreen.assertRowSelected("2 Canberra, Australian Capital Territory", substring = false)

        activityRobot.back()
        activityRobot.await("2 Settings")
        activityRobot.back()
        activityRobot.await(homeFirstRow)
        locationsScreen.openLocations("1 Wollongong", substring = true)

        locationsScreen.assertRowSelected("2 Canberra, Australian Capital Territory", substring = false)
        activityRobot.press(KeyEvent.KEYCODE_DPAD_CENTER)
        activityRobot.await("2 Canberra, Australian Capital Territory · Active")
    }

    /**
     * About scrolls, so its highlight is a scroll position as much as a selection:
     * to the third paragraph, out, back in from Settings' still-restored About row,
     * and the third paragraph is the selected block again.
     */
    @Test
    fun about_restores_the_paragraph_it_was_left_on() {
        settingsScreen.openAbout()

        down(2)
        settingsScreen.assertRowSelected("Radar data © Bureau of Meteorology", substring = true)

        activityRobot.back()
        activityRobot.await(settingsFirstRow, substring = true)

        // Settings kept its own highlight on the About row, so OK reopens About.
        activityRobot.press(KeyEvent.KEYCODE_DPAD_CENTER)
        activityRobot.await("This app requests no phone permissions.")

        settingsScreen.assertRowSelected("Radar data © Bureau of Meteorology", substring = true)
    }

    /**
     * The read-only lists are long enough that losing the row means scrolling back:
     * three Downs leave Today on its fourth hour and Week on its fourth day, and
     * Back plus the same digit must return to that row, not row one.
     */
    @Test
    fun today_and_week_restore_the_row_they_were_left_on() {
        seedFourRowDay()

        home.openToday()
        activityRobot.await("32.0°", substring = true)
        down(3)
        home.assertRowSelected("4 am · 35.0°", substring = true)

        activityRobot.back()
        activityRobot.await(homeFirstRow)
        home.openToday()
        activityRobot.await("35.0°", substring = true)
        home.assertRowSelected("4 am · 35.0°", substring = true)

        activityRobot.back()
        activityRobot.await(homeFirstRow)
        home.openWeek()
        activityRobot.await("Today · 20°/8°")
        down(3)
        home.assertRowSelected("Thu · 23°/11°")

        activityRobot.back()
        activityRobot.await(homeFirstRow)
        home.openWeek()
        activityRobot.await("Thu · 23°/11°")
        home.assertRowSelected("Thu · 23°/11°")
    }
}
