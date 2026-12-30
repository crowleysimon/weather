package com.crowleysimon.weather

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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
import com.crowleysimon.weather.testing.dispatchKey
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

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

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
        await(homeFirstRow)
    }

    // ---------------------------------------------------------------- helpers

    private fun await(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 10_000) { matches(text, substring) }
    }

    private fun matches(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes().isNotEmpty()

    private fun press(keyCode: Int) {
        composeRule.activity.dispatchKey(keyCode)
        composeRule.waitForIdle()
    }

    private fun down(times: Int) = repeat(times) { press(KeyEvent.KEYCODE_DPAD_DOWN) }

    private fun back() {
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
    }

    /**
     * Asserts *which* row the list has selected, through the `Selected` semantics
     * `FocusableRow` publishes for `index == selectedIndex && hasFocus`.
     */
    private fun assertRowSelected(text: String, substring: Boolean = false) {
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText(text, substring = substring)),
            useUnmergedTree = true,
        ).assertIsSelected()
    }

    private fun openSettings() {
        press(KeyEvent.KEYCODE_STAR)
        await("2 Settings")
        press(KeyEvent.KEYCODE_2)
        await(settingsFirstRow, substring = true)
    }

    private fun openAbout() {
        openSettings()
        down(4)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("This app requests no phone permissions.")
    }

    /**
     * Four hours and four days from an early-morning pinned clock. Four is the
     * smallest list where Down three times leaves a row that cannot be mistaken for
     * the first, and the fixed instant keeps both screens' labels off the wall clock.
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
        assertRowSelected("3 Radar")

        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("No radar frames")

        back()
        await(homeFirstRow)

        assertRowSelected("3 Radar")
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
        await("9.7°")

        down(2)
        assertRowSelected("3 Radar")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("No radar frames")

        back()
        await(homeFirstRow)
        composeRule.waitForIdle()

        assertRowSelected("3 Radar")
        composeRule.waitUntil(timeoutMillis = 5_000) { conditionsBlockStartsInsideTheList() }
        assertTrue(
            "the conditions block must not be dragged above the list viewport",
            conditionsBlockStartsInsideTheList(),
        )
        composeRule.onNodeWithText("Overcast").assertIsDisplayed()
    }

    /**
     * True while the current-conditions headline starts below the list's top edge.
     * `boundsInRoot` keeps the block's real position even when the list clips it,
     * so a block dragged off the top reads as "above the viewport" rather than
     * merely "not displayed".
     */
    private fun conditionsBlockStartsInsideTheList(): Boolean {
        val viewport = composeRule.onAllNodes(hasScrollAction()).fetchSemanticsNodes()
            .firstOrNull() ?: return false
        val temperature = composeRule.onAllNodesWithText("9.7°").fetchSemanticsNodes()
            .firstOrNull() ?: return false
        return temperature.boundsInRoot.top > viewport.boundsInRoot.top
    }

    /**
     * Settings to row 4, Back to Home, back in through the real digit — the row must
     * still be the highlighted one, and row 1 must not be.
     */
    @Test
    fun settings_restores_the_row_it_was_left_on() {
        openSettings()

        down(3)
        assertRowSelected("4 Clear tile cache")

        back()
        await("2 Settings")
        back()
        await(homeFirstRow)
        openSettings()

        assertRowSelected("4 Clear tile cache")
        // Row 1 is not the selected row — and it has to exist to be asserted at all.
        composeRule.onNode(
            isNotSelected() and hasAnyDescendant(hasText("1 Refresh interval: 1 hour")),
            useUnmergedTree = true,
        ).assertIsNotSelected()
    }

    /**
     * Locations to row 2, out and back, and then the restored highlight is used: OK
     * has to activate the *restored* row, not whatever the list reopened on.
     */
    @Test
    fun locations_restores_the_row_it_was_left_on() {
        runBlocking { locations.addCanberra() }
        press(KeyEvent.KEYCODE_STAR)
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)
        await("1 Wollongong", substring = true)

        down(1)
        assertRowSelected("2 Canberra, Australian Capital Territory")

        back()
        await("1 Locations")
        press(KeyEvent.KEYCODE_1)
        await("1 Wollongong", substring = true)

        assertRowSelected("2 Canberra, Australian Capital Territory")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("2 Canberra, Australian Capital Territory · Active")
    }

    /**
     * About scrolls, so its highlight is a scroll position as much as a selection:
     * to the third paragraph, out, back in from Settings' still-restored About row,
     * and the third paragraph is the selected block again.
     */
    @Test
    fun about_restores_the_paragraph_it_was_left_on() {
        openAbout()

        down(2)
        assertRowSelected("Radar data © Bureau of Meteorology", substring = true)

        back()
        await(settingsFirstRow, substring = true)

        // Settings kept its own highlight on the About row, so OK reopens About.
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        await("This app requests no phone permissions.")

        assertRowSelected("Radar data © Bureau of Meteorology", substring = true)
    }

    /**
     * The read-only lists are long enough that losing the row means scrolling back:
     * three Downs leave Today on its fourth hour and Week on its fourth day, and
     * Back plus the same digit must return to that row, not row one.
     */
    @Test
    fun today_and_week_restore_the_row_they_were_left_on() {
        seedFourRowDay()

        press(KeyEvent.KEYCODE_1)
        await("Today")
        await("32.0°", substring = true)
        down(3)
        assertRowSelected("4 am · 35.0°", substring = true)

        back()
        await(homeFirstRow)
        press(KeyEvent.KEYCODE_1)
        await("Today")
        await("35.0°", substring = true)
        assertRowSelected("4 am · 35.0°", substring = true)

        back()
        await(homeFirstRow)
        press(KeyEvent.KEYCODE_2)
        await("Week")
        await("Today · 20°/8°")
        down(3)
        assertRowSelected("Thu · 23°/11°")

        back()
        await(homeFirstRow)
        press(KeyEvent.KEYCODE_2)
        await("Week")
        await("Thu · 23°/11°")
        assertRowSelected("Thu · 23°/11°")
    }
}
