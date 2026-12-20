package com.crowleysimon.weather

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.MutableTestClock
import com.crowleysimon.weather.network.DailyBlock
import com.crowleysimon.weather.settings.SettingsStore
import com.crowleysimon.weather.testing.ForecastTestServer
import com.crowleysimon.weather.testing.SAMPLE_SEED_INSTANT
import com.crowleysimon.weather.testing.TestOpenMeteo
import com.crowleysimon.weather.testing.addCanberra
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.dispatchKey
import com.crowleysimon.weather.testing.liveSampleForecast
import com.crowleysimon.weather.testing.realForecastFixture
import com.crowleysimon.weather.testing.saveSample
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end multi-location and global-key flows on the `Today` and `Week` screens:
 *
 * - Pressing `#` while viewing `Today` or `Week` cycles the active location in place
 *   and re-renders the new location's hourly/daily rows (and persists when returning
 *   to `Home`).
 * - Pressing `Call` while viewing `Today` or `Week` refreshes all saved locations
 *   through the real `OpenMeteoClient` over `MockWebServer` and updates the open
 *   screen live — and switching to the second location via `#` immediately reflects
 *   its newly fetched forecast without a second network request.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class MultiLocationForecastFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var openMeteo: TestOpenMeteo

    @Inject
    lateinit var clock: MutableTestClock

    private lateinit var server: ForecastTestServer
    private lateinit var wollongongId: String
    private lateinit var canberraId: String

    @Before
    fun setUp() {
        hiltRule.inject()
        clock.set(SAMPLE_SEED_INSTANT)
        server = ForecastTestServer()
        openMeteo.server = server
        runBlocking {
            wollongongId = locations.addSample()
            forecasts.saveSample(locations.get(wollongongId)!!, clock)

            canberraId = locations.addCanberra()
            val canberra = locations.get(canberraId)!!
            val baseCanberra = liveSampleForecast(canberra.timezone, temperatureC = 21.3, clock = clock)
            // Distinct daily min/max (14..28 -> "28°/14°") so Week's location switch
            // is proved by the forecast values changing, not only the header subtitle.
            forecasts.save(
                canberra,
                baseCanberra.copy(
                    daily = DailyBlock(
                        time = baseCanberra.daily!!.time,
                        weatherCode = listOf(0, 1, 2),
                        temperature2mMax = listOf(28.0, 26.0, 24.0),
                        temperature2mMin = listOf(14.0, 13.0, 12.0),
                        precipitationSum = listOf(0.0, 0.0, 0.0),
                        precipitationProbabilityMax = listOf(5, 10, 15),
                    ),
                ),
            )
            settings.setActiveLocationId(wollongongId)
        }
        await("9.7°")
    }

    @After
    fun tearDown() {
        openMeteo.server = null
        server.close()
    }

    // ---------------------------------------------------------------- helpers

    private fun await(text: String, substring: Boolean = false) {
        composeRule.waitUntil(timeoutMillis = 15_000) { matches(text, substring) }
    }

    private fun matches(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes().isNotEmpty()

    private fun press(keyCode: Int) {
        composeRule.activity.dispatchKey(keyCode)
        composeRule.waitForIdle()
    }

    private fun back() {
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    // ------------------------------------------------------------------ tests

    @Test
    fun pound_on_today_switches_hourly_rows_live_and_wraps_back() {
        press(KeyEvent.KEYCODE_1)
        await("9.7° · Light drizzle", substring = true)
        composeRule.onNodeWithText("Wollongong", substring = true).assertIsDisplayed()

        // `#` cycles to Canberra in place on Today.
        press(KeyEvent.KEYCODE_POUND)
        await("21.3° · Light drizzle", substring = true)
        composeRule.onNodeWithText("Canberra", substring = true).assertIsDisplayed()

        // `#` again wraps back to Wollongong.
        press(KeyEvent.KEYCODE_POUND)
        await("9.7° · Light drizzle", substring = true)
        composeRule.onNodeWithText("Wollongong", substring = true).assertIsDisplayed()

        // Back returns to Home still on Wollongong.
        back()
        await("1 Today")
        composeRule.onNodeWithText("9.7°").assertIsDisplayed()
    }

    @Test
    fun pound_on_week_switches_daily_rows_live_and_persists_back_to_home() {
        press(KeyEvent.KEYCODE_2)
        await("Today · 20°/8°")
        composeRule.onNodeWithText("Wollongong", substring = true).assertIsDisplayed()

        // `#` cycles to Canberra in place on Week.
        press(KeyEvent.KEYCODE_POUND)
        await("Today · 28°/14°")
        composeRule.onNodeWithText("Canberra", substring = true).assertIsDisplayed()

        // Back returns to Home showing Canberra's current reading.
        back()
        await("1 Today")
        await("21.3°")
        composeRule.onNodeWithText("Canberra", substring = true).assertIsDisplayed()
    }

    @Test
    fun call_key_from_today_refreshes_all_locations_over_http_and_updates_live() {
        press(KeyEvent.KEYCODE_1)
        await("9.7° · Light drizzle", substring = true)

        // First request refreshes Wollongong (21:00 = 9.5° Overcast 6%).
        val wollongongPayload = realForecastFixture()
        // Second request refreshes Canberra with a distinct 21:00 temperature (15.4°).
        val canberraPayload = wollongongPayload.replace(",9.7,9.5,8.9,", ",16.0,15.4,14.8,")
        server.enqueue(wollongongPayload)
        server.enqueue(canberraPayload)

        press(KeyEvent.KEYCODE_CALL)

        // Today updates live for Wollongong without leaving the screen.
        await("9.5° · Overcast · 6%", substring = true)
        assertEquals(
            "a single Call press must refresh every saved location",
            2,
            server.requests.size,
        )

        // Cycling to Canberra via `#` immediately shows its freshly fetched hourly row
        // without triggering any additional HTTP requests.
        press(KeyEvent.KEYCODE_POUND)
        await("15.4° · Overcast · 6%", substring = true)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun call_key_from_week_refreshes_over_http_and_updates_daily_rows_live() {
        // Start on Canberra so Today's seeded range is "Today · 28°/14°", distinct from
        // the fixture's "Today · 20°/8°".
        press(KeyEvent.KEYCODE_POUND)
        await("21.3°")
        press(KeyEvent.KEYCODE_2)
        await("Today · 28°/14°")

        // OpenMeteoRefresher refreshes Wollongong first, then Canberra.
        server.enqueue(realForecastFixture())
        server.enqueue(realForecastFixture())

        press(KeyEvent.KEYCODE_CALL)

        // Week updates live from Canberra's seeded 28°/14° to the fixture's 20°/8°.
        await("Today · 20°/8°")
        composeRule.onNodeWithText("16% · 0.2 mm · Light drizzle").assertIsDisplayed()
        assertEquals(2, server.requests.size)
    }
}
