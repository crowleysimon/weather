package com.crowleysimon.weather

import android.os.Looper
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.weather.data.ForecastDao
import com.crowleysimon.weather.data.ForecastRepository
import com.crowleysimon.weather.data.LocationRepository
import com.crowleysimon.weather.di.MutableTestClock
import com.crowleysimon.weather.testing.ForecastTestServer
import com.crowleysimon.weather.testing.SAMPLE_SEED_INSTANT
import com.crowleysimon.weather.testing.TestOpenMeteo
import com.crowleysimon.weather.testing.TestRefresher
import com.crowleysimon.weather.testing.addSample
import com.crowleysimon.weather.testing.dispatchKey
import com.crowleysimon.weather.testing.realForecastFixture
import com.crowleysimon.weather.testing.saveSample
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.Duration
import java.util.concurrent.CountDownLatch
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The refresh path across the real network boundary.
 *
 * Weather is the one app in the family with a live dependency, and guidelines §6 ask
 * for `MockWebServer` plus the *real* client rather than a fake payload. So these
 * tests attach a server to [TestOpenMeteo] and press the real Call key: what runs is
 * `MainActivity.onKeyDown` -> `RefreshState` -> the real `OpenMeteoRefresher` -> a
 * real `OkHttpClient` -> a local socket -> the real `OpenMeteoClient` decoding the
 * recorded Open-Meteo body -> the real `ForecastRepository` writing Room -> the real
 * `HomeViewModel` reading it back. Only the host is different.
 *
 * The banner cases are here for the same reason. A refresh that fails must be
 * *visible* and must recover, which is the promise `RefreshState` makes and the one
 * a unit test on the refresher alone cannot check: it never sees the screen.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class ForecastNetworkFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var locations: LocationRepository

    @Inject
    lateinit var forecasts: ForecastRepository

    @Inject
    lateinit var refresher: TestRefresher

    @Inject
    lateinit var openMeteo: TestOpenMeteo

    @Inject
    lateinit var forecastDao: ForecastDao

    /** The graph's clock, pinned by the age-line test. */
    @Inject
    lateinit var clock: MutableTestClock

    private lateinit var server: ForecastTestServer

    /** The Home subtitle, which `ScreenHeader` renders as `"  $subtitle"`. */
    private val failedBanner = "Update failed"
    private val neverUpdated = "Not yet updated"

    @Before
    fun setUp() {
        hiltRule.inject()
        server = ForecastTestServer()
        openMeteo.server = server
        runBlocking {
            val id = locations.addSample()
            forecasts.saveSample(locations.get(id)!!)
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

    private fun storedTemperature(): Double? = runBlocking {
        forecasts.observeCurrent(locations.allActive().single().id).first()?.temperatureC
    }

    // ------------------------------------------------------------------ happy

    @Test
    fun the_call_key_refreshes_through_the_real_client_and_home_renders_the_response() {
        server.enqueue(realForecastFixture())

        press(KeyEvent.KEYCODE_CALL)

        // The recorded payload says 8.7 °C; the seed said 9.7 °C. Only the real
        // client decoding a real body can move Home from one to the other.
        await("8.7°")
        assertEquals(8.7, storedTemperature()!!, 0.001)
        composeRule.onNodeWithText("8.7°").assertIsDisplayed()
    }

    /** Not just the temperature: every decoded field the Home block renders. */
    @Test
    fun the_real_clients_decoding_reaches_every_field_home_shows() {
        server.enqueue(realForecastFixture())

        press(KeyEvent.KEYCODE_CALL)
        await("8.7°")

        // apparent 5.6, humidity 80, wind 13.7 kph at 103° — all from the fixture.
        composeRule.onNodeWithTag("weather-metrics-bar").assertIsDisplayed()
        composeRule.onNodeWithText("Feels").assertIsDisplayed()
        composeRule.onNodeWithText("5.6°").assertIsDisplayed()
        composeRule.onNodeWithText("Humid").assertIsDisplayed()
        composeRule.onNodeWithText("80%").assertIsDisplayed()
        composeRule.onNodeWithText("Wind").assertIsDisplayed()
        composeRule.onNodeWithText("14 km/h").assertIsDisplayed()
    }

    @Test
    fun the_request_carries_the_documented_parameters_and_the_app_user_agent() {
        server.enqueue(realForecastFixture())

        press(KeyEvent.KEYCODE_CALL)
        await("8.7°")

        val request = server.requests.last { it.url.encodedPath == "/v1/forecast" }
        assertEquals("-34.42", request.url.queryParameter("latitude"))
        assertEquals("150.89", request.url.queryParameter("longitude"))
        assertEquals("Australia/Sydney", request.url.queryParameter("timezone"))
        assertEquals("7", request.url.queryParameter("forecast_days"))
        assertEquals(
            "temperature_2m,apparent_temperature,relative_humidity_2m,precipitation," +
                "weather_code,wind_speed_10m,wind_direction_10m,is_day",
            request.url.queryParameter("current"),
        )
        assertTrue(
            "the app must identify itself, as OSM's tile policy requires",
            request.header("User-Agent").orEmpty().startsWith("Weather/"),
        )
    }

    // ------------------------------------------------------------ failure path

    @Test
    fun a_failed_refresh_surfaces_the_banner_and_keeps_the_last_good_reading() {
        server.enqueueError()

        press(KeyEvent.KEYCODE_CALL)

        // `ScreenHeader` prefixes the subtitle with two spaces, so match a substring.
        await(failedBanner, substring = true)
        assertTrue("the failure banner must be visible", matches(failedBanner, substring = true))
        // A failed refresh must not blank the app: the last good reading stays.
        composeRule.onAllNodesWithText("9.7°").onFirst().assertIsDisplayed()
        assertEquals(9.7, storedTemperature()!!, 0.001)
    }

    @Test
    fun a_retry_after_a_failure_recovers_and_clears_the_banner() {
        server.enqueueError()
        press(KeyEvent.KEYCODE_CALL)
        await(failedBanner, substring = true)

        server.enqueue(realForecastFixture())
        press(KeyEvent.KEYCODE_CALL)

        await("8.7°")
        assertTrue(
            "the failure banner must clear once a refresh succeeds",
            !matches(failedBanner, substring = true),
        )
        assertEquals(8.7, storedTemperature()!!, 0.001)
    }

    /** A refresh with nothing saved must not touch the network at all. */
    @Test
    fun a_refresh_with_no_locations_makes_no_request() {
        runBlocking { locations.delete(locations.allActive().single().id) }
        await("No saved location")
        val before = server.requests.size

        press(KeyEvent.KEYCODE_CALL)
        composeRule.waitUntil(timeoutMillis = 5_000) { refresher.refreshAllCalls >= 1 }

        assertEquals("an empty graph must not call the API", before, server.requests.size)
        assertTrue("and it must not show a failure", !matches(failedBanner, substring = true))
    }

    // ------------------------------------------------------------- live status

    /**
     * N04. "Updating…" is only observable *while* a refresh is in flight, so the
     * request is held at the client boundary (`ForecastTestServer.requestGate`)
     * rather than raced against a response delay. The old reading must stay on
     * screen for the whole in-flight window, and the status must clear when the
     * response lands.
     */
    @Test
    fun an_in_flight_refresh_says_updating_until_the_response_lands() {
        server.enqueue(realForecastFixture())
        val gate = CountDownLatch(1)
        server.requestGate = gate

        press(KeyEvent.KEYCODE_CALL)

        // `ScreenHeader` prefixes the subtitle with two spaces, so match a substring.
        await("Updating…", substring = true)
        assertTrue(
            "an in-flight refresh must say so",
            matches("Updating…", substring = true),
        )
        // The response is still held: the last good reading has to stay put.
        composeRule.onAllNodesWithText("9.7°").onFirst().assertIsDisplayed()

        gate.countDown()
        server.requestGate = null

        await("8.7°")
        composeRule.waitUntil(timeoutMillis = 5_000) {
            !matches("Updating…", substring = true)
        }
        assertTrue(
            "the in-flight status must clear once the response lands",
            !matches("Updating…", substring = true),
        )
    }

    /**
     * N05. Both age-line states through the running screen. The first half has no
     * current row at all ("Not yet updated"); the second seeds a reading at the
     * pinned instant and moves the graph clock five minutes on, so the exact
     * "Updated 5 min ago" literal is what the formatter produces for that offset —
     * no wall-clock race, no timer. The age is re-derived on Home's 30 s ticker, so
     * the test advances the main looper past one interval deterministically.
     */
    @Test
    fun the_age_line_tracks_the_last_update_and_says_never_updated_without_one() {
        val location = runBlocking { locations.allActive().single() }

        runBlocking { forecastDao.deleteForecastFor(location.id) }
        await(neverUpdated, substring = true)
        assertTrue("no reading must read as never updated", matches(neverUpdated, substring = true))

        clock.set(SAMPLE_SEED_INSTANT)
        runBlocking { forecasts.saveSample(location, clock) }
        clock.set(SAMPLE_SEED_INSTANT.plus(Duration.ofMinutes(5)))
        // The age is re-derived from the graph clock by Home's 30 s ticker: 31 s of
        // main-looper time crosses the interval without touching the wall clock.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(31))
        composeRule.waitForIdle()

        await("Updated 5 min ago", substring = true)
        composeRule.onNodeWithText("Updated 5 min ago", substring = true).assertIsDisplayed()
        assertTrue(
            "the age line must replace the never-updated state once a reading exists",
            !matches(neverUpdated, substring = true),
        )
    }

    /**
     * N07. The live seed's daily rows carry 29% today; the running screen renders
     * the Rain metric cell and the 4-hour strip from what Room holds.
     */
    @Test
    fun home_renders_the_seeded_rain_chances() {
        await("29%")
        composeRule.onNodeWithTag("weather-metrics-bar").assertIsDisplayed()
        composeRule.onNodeWithText("Rain").assertIsDisplayed()
        composeRule.onNodeWithText("29%").assertIsDisplayed()
        composeRule.onNodeWithTag("weather-hourly-strip").assertIsDisplayed()
    }
}
